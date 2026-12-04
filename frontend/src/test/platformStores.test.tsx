import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import DashboardLayout from '../components/DashboardLayout';
import PlatformStoresPage from '../pages/platform/PlatformStoresPage';
import { useAuthStore } from '../store/authStore';
import { platformStoreService } from '../services/platformStoreService';
import checkDatabaseHealth from '../services/healthService';

vi.mock('../services/healthService', () => ({
    default: vi.fn().mockResolvedValue(true),
}));

vi.mock('../services/platformStoreService', () => ({
    platformStoreService: {
        list: vi.fn(),
        create: vi.fn(),
        update: vi.fn(),
        updateStatus: vi.fn(),
        addOwner: vi.fn(),
    },
}));

describe('PR B Platform Stores UI & Header Store Badge', () => {
    beforeEach(() => {
        vi.clearAllMocks();
        vi.mocked(checkDatabaseHealth).mockResolvedValue(true);
    });

    it('renders active store name badge in top header for store users and Platform Stores nav only for SUPER_ADMIN', () => {
        useAuthStore.setState({
            user: {
                id: 10,
                username: 'blr_owner',
                fullName: 'Rohan Kulkarni',
                role: 'ADMIN',
                storeId: 2,
                storeName: 'Bengaluru Sanitaryware Hub',
            },
            isAuthenticated: true,
        });

        const { rerender } = render(
            <MemoryRouter initialEntries={['/dashboard']}>
                <DashboardLayout>
                    <div>Store View</div>
                </DashboardLayout>
            </MemoryRouter>
        );

        expect(screen.getByTestId('active-store-badge')).toHaveTextContent('Bengaluru Sanitaryware Hub');
        expect(screen.queryByRole('link', { name: /Platform Stores/i })).not.toBeInTheDocument();

        useAuthStore.setState({
            user: {
                id: 1,
                username: 'superadmin',
                fullName: 'Platform Super Admin',
                role: 'SUPER_ADMIN',
                storeId: null,
                storeName: null,
            },
            isAuthenticated: true,
        });

        rerender(
            <MemoryRouter initialEntries={['/platform/stores']}>
                <DashboardLayout>
                    <div>Platform View</div>
                </DashboardLayout>
            </MemoryRouter>
        );

        expect(screen.queryByTestId('active-store-badge')).not.toBeInTheDocument();
        expect(screen.getByTestId('platform-admin-badge')).toHaveTextContent('Platform Control Plane');
        expect(screen.getByRole('link', { name: /Platform Stores/i })).toHaveAttribute('href', '/platform/stores');
    });

    it('renders stores list with metrics, creates store + owner, and toggles suspend status', async () => {
        vi.mocked(platformStoreService.list).mockResolvedValue([
            {
                id: 1,
                code: 'DEFAULT',
                name: 'Default Store',
                gstNumber: '27DEFAULT0001Z1',
                contactEmail: 'default@store.local',
                contactPhone: '9000000001',
                isActive: true,
                userCount: 5,
                productCount: 42,
                orderCount: 18,
            },
        ]);
        vi.mocked(platformStoreService.create).mockResolvedValue({
            id: 2,
            code: 'BLR_SOUTH',
            name: 'South Bathware',
            isActive: true,
            userCount: 1,
            productCount: 0,
            orderCount: 0,
        });
        vi.mocked(platformStoreService.updateStatus).mockResolvedValue({
            id: 1,
            code: 'DEFAULT',
            name: 'Default Store',
            isActive: false,
            userCount: 5,
            productCount: 42,
            orderCount: 18,
        });

        render(<PlatformStoresPage />);

        await waitFor(() => {
            expect(screen.getByText('Default Store')).toBeInTheDocument();
        });
        expect(screen.getByText('42')).toBeInTheDocument();
        expect(screen.getByText('18')).toBeInTheDocument();

        fireEvent.change(screen.getByLabelText(/Store Code/i), { target: { value: 'blr_south' } });
        fireEvent.change(screen.getByLabelText(/Store Name/i), { target: { value: 'South Bathware' } });
        fireEvent.change(screen.getByLabelText(/Owner Full Name/i), { target: { value: 'Asha Rao' } });
        fireEvent.change(screen.getByLabelText(/Owner Username/i), { target: { value: 'asha_blr' } });
        fireEvent.change(screen.getByLabelText(/Owner Email/i), { target: { value: 'asha@bathware.local' } });
        fireEvent.change(screen.getByLabelText(/Temporary Password/i), { target: { value: 'Password@123' } });

        fireEvent.click(screen.getByRole('button', { name: /Create Store & Owner/i }));

        await waitFor(() => {
            expect(platformStoreService.create).toHaveBeenCalledWith(expect.objectContaining({
                code: 'BLR_SOUTH',
                name: 'South Bathware',
                ownerUsername: 'asha_blr',
                ownerEmail: 'asha@bathware.local',
            }));
        });

        fireEvent.click(screen.getByRole('button', { name: /Suspend Default Store/i }));

        await waitFor(() => {
            expect(platformStoreService.updateStatus).toHaveBeenCalledWith(1, false);
        });
    });
});
