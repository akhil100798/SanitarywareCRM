import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import api from '../services/api';
import { authService } from '../services/authService';
import { useAuthStore } from '../store/authStore';
import LoginPage from '../pages/LoginPage';
import ForgotPasswordPage from '../pages/ForgotPasswordPage';
import ResetPasswordPage from '../pages/ResetPasswordPage';
import ProfilePage from '../pages/ProfilePage';

const routerFuture = { v7_startTransition: true, v7_relativeSplatPath: true };

describe('Auth hardening and cold-start UX', () => {
    beforeEach(() => {
        sessionStorage.clear();
        useAuthStore.setState({ user: null, isAuthenticated: false });
    });

    afterEach(() => {
        vi.useRealTimers();
        vi.restoreAllMocks();
    });

    it('authService.login uses 65s timeout, notifies slow wakeup after 5s, and retries transient errors once', async () => {
        vi.useFakeTimers();
        const slowCalls = [];
        const postSpy = vi.spyOn(api, 'post')
            .mockImplementationOnce(() => new Promise((_resolve, reject) => {
                setTimeout(() => reject({ code: 'ECONNABORTED' }), 5500);
            }))
            .mockResolvedValueOnce({
                data: {
                    token: 'jwt-recovered',
                    id: 1,
                    username: 'admin',
                    role: 'ADMIN',
                },
            });

        const loginPromise = authService.login('admin', 'secret', {
            onSlowWakeup: (flag) => slowCalls.push(flag),
        });

        await vi.advanceTimersByTimeAsync(5600);
        const user = await loginPromise;

        expect(slowCalls).toContain(true);
        expect(postSpy).toHaveBeenCalledTimes(2);
        expect(postSpy).toHaveBeenCalledWith(
            '/auth/login',
            { username: 'admin', password: 'secret' },
            { timeout: 65000 }
        );
        expect(user.username).toBe('admin');
        expect(sessionStorage.getItem('token')).toBe('jwt-recovered');
    });

    it('LoginPage shows cold-start banner on slow wakeup and transitions to TOTP verification', async () => {
        let resolveLogin;
        const loginSpy = vi.fn((_u, _p, opts) => new Promise((resolve) => {
            opts?.onSlowWakeup?.(true);
            resolveLogin = resolve;
        }));
        const verifySpy = vi.fn(async () => ({ id: 1, username: 'admin', role: 'ADMIN' }));
        useAuthStore.setState({ login: loginSpy, verifyTwoFactor: verifySpy });

        render(
            <MemoryRouter future={routerFuture} initialEntries={['/login']}>
                <Routes>
                    <Route path="/login" element={<LoginPage />} />
                    <Route path="/dashboard" element={<div>Dashboard Home</div>} />
                </Routes>
            </MemoryRouter>
        );

        expect(screen.getByText(/Forgot password\?/i)).toBeInTheDocument();

        fireEvent.change(screen.getByLabelText(/Username/i), { target: { value: 'admin' } });
        fireEvent.change(screen.getByLabelText(/^Password$/i), { target: { value: 'StrongPass1!' } });
        fireEvent.click(screen.getByRole('button', { name: /Sign In/i }));

        await waitFor(() => {
            expect(screen.getByText(/Waking up backend server, please wait\.\.\./i)).toBeInTheDocument();
        });

        resolveLogin({
            requiresTwoFactor: true,
            challengeToken: '2fa-challenge-jwt',
        });

        await waitFor(() => {
            expect(screen.getByLabelText(/6-Digit Authenticator Code/i)).toBeInTheDocument();
        });

        fireEvent.change(screen.getByLabelText(/6-Digit Authenticator Code/i), { target: { value: '123456' } });
        fireEvent.click(screen.getByRole('button', { name: /Verify Code/i }));

        await waitFor(() => {
            expect(verifySpy).toHaveBeenCalledWith('2fa-challenge-jwt', '123456');
            expect(screen.getByText('Dashboard Home')).toBeInTheDocument();
        });
    });

    it('ForgotPasswordPage submits reset request and shows confirmation state', async () => {
        const postSpy = vi.spyOn(authService, 'requestPasswordReset').mockResolvedValue({
            message: 'Sent',
        });

        render(
            <MemoryRouter future={routerFuture} initialEntries={['/forgot-password']}>
                <ForgotPasswordPage />
            </MemoryRouter>
        );

        fireEvent.change(screen.getByLabelText(/Email Address/i), { target: { value: 'admin@store.com' } });
        fireEvent.click(screen.getByRole('button', { name: /Send Reset Link/i }));

        await waitFor(() => {
            expect(postSpy).toHaveBeenCalledWith('admin@store.com');
            expect(screen.getByRole('status')).toHaveTextContent(/admin@store\.com/i);
        });
    });

    it('ResetPasswordPage validates matching password and posts token', async () => {
        const resetSpy = vi.spyOn(authService, 'resetPassword').mockResolvedValue({ message: 'Reset done' });

        render(
            <MemoryRouter future={routerFuture} initialEntries={['/reset-password?token=raw-reset-tok']}>
                <Routes>
                    <Route path="/reset-password" element={<ResetPasswordPage />} />
                    <Route path="/login" element={<div>Login Screen</div>} />
                </Routes>
            </MemoryRouter>
        );

        fireEvent.change(screen.getByLabelText(/^New Password$/i), { target: { value: 'NewStrong123!' } });
        fireEvent.change(screen.getByLabelText(/^Confirm New Password$/i), { target: { value: 'NewStrong123!' } });
        fireEvent.click(screen.getByRole('button', { name: /Update Password/i }));

        await waitFor(() => {
            expect(resetSpy).toHaveBeenCalledWith('raw-reset-tok', 'NewStrong123!');
            expect(screen.getByText('Login Screen')).toBeInTheDocument();
        });
    });

    it('ProfilePage displays TOTP 2FA controls only for ADMIN accounts', async () => {
        const setupSpy = vi.spyOn(authService, 'setupTwoFactor').mockResolvedValue({
            secret: 'JBSWY3DPEHPK3PXP',
            otpauthUri: 'otpauth://totp/HydroSleek:admin?secret=JBSWY3DPEHPK3PXP',
        });
        const enableSpy = vi.spyOn(authService, 'enableTwoFactor').mockResolvedValue({ message: 'Enabled' });

        useAuthStore.setState({
            user: { id: 1, username: 'admin', fullName: 'Admin', email: 'a@b.com', role: 'ADMIN', totpEnabled: false },
            isAuthenticated: true,
        });

        const { unmount } = render(<ProfilePage />);
        expect(screen.getByText(/Two-Factor Authentication \(TOTP\)/i)).toBeInTheDocument();

        fireEvent.click(screen.getByRole('button', { name: /Set Up Authenticator 2FA/i }));
        await waitFor(() => {
            expect(setupSpy).toHaveBeenCalled();
            expect(screen.getByText(/JBSWY3DPEHPK3PXP/)).toBeInTheDocument();
        });

        fireEvent.change(screen.getByLabelText(/TOTP verification code/i), { target: { value: '654321' } });
        fireEvent.click(screen.getByRole('button', { name: /Verify & Enable/i }));

        await waitFor(() => {
            expect(enableSpy).toHaveBeenCalledWith('654321');
        });
        unmount();

        useAuthStore.setState({
            user: { id: 2, username: 'sales1', fullName: 'Sales User', email: 's@b.com', role: 'SALES', totpEnabled: false },
            isAuthenticated: true,
        });
        render(<ProfilePage />);
        expect(screen.queryByText(/Two-Factor Authentication \(TOTP\)/i)).not.toBeInTheDocument();
    });
});
