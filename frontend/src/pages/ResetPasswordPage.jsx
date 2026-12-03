import { useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { authService } from '../services/authService';
import toast from 'react-hot-toast';
import { Droplet, Lock, Loader2, Eye, EyeOff, ArrowLeft } from 'lucide-react';

const ResetPasswordPage = () => {
    const [searchParams] = useSearchParams();
    const initialToken = searchParams.get('token') || '';
    const [token, setToken] = useState(initialToken);
    const [newPassword, setNewPassword] = useState('');
    const [confirmPassword, setConfirmPassword] = useState('');
    const [showPassword, setShowPassword] = useState(false);
    const [loading, setLoading] = useState(false);
    const [errorMsg, setErrorMsg] = useState('');
    const navigate = useNavigate();

    const handleSubmit = async (e) => {
        e.preventDefault();
        setErrorMsg('');

        if (!token.trim()) {
            setErrorMsg('Reset token is missing from the URL.');
            return;
        }
        if (newPassword.length < 8) {
            setErrorMsg('Password must be at least 8 characters long.');
            return;
        }
        if (newPassword !== confirmPassword) {
            setErrorMsg('Passwords do not match.');
            return;
        }

        setLoading(true);
        try {
            await authService.resetPassword(token.trim(), newPassword);
            toast.success('Password reset successfully! Sign in with your new password.');
            navigate('/login');
        } catch (error) {
            const msg = error.response?.data?.message || 'Invalid or expired reset token';
            setErrorMsg(msg);
            toast.error(msg);
        } finally {
            setLoading(false);
        }
    };

    return (
        <div className="min-h-screen flex items-center justify-center bg-[#F8FAFC] px-4 py-12">
            <div className="bg-white border border-slate-200 p-8 rounded-2xl shadow-sm w-full max-w-md">
                <div className="text-center mb-8">
                    <div className="inline-flex items-center justify-center bg-[#0F766E] p-3.5 rounded-2xl text-white shadow-sm mb-4">
                        <Droplet size={28} className="fill-current" aria-hidden="true" />
                    </div>
                    <h1 className="text-2xl font-extrabold text-slate-900 tracking-tight">Choose New Password</h1>
                    <p className="text-slate-600 text-sm mt-1.5">Set a strong password (minimum 8 characters)</p>
                </div>

                {errorMsg && (
                    <div role="alert" className="mb-5 p-3.5 bg-[#FEF2F2] border border-[#FECACA] text-[#DC2626] rounded-xl text-center text-xs font-semibold">
                        {errorMsg}
                    </div>
                )}

                <form onSubmit={handleSubmit} className="space-y-4">
                    {!initialToken && (
                        <div className="space-y-1.5">
                            <label htmlFor="reset-token" className="block text-xs font-bold text-slate-600 uppercase tracking-wider">
                                Reset Token
                            </label>
                            <input
                                id="reset-token"
                                type="text"
                                value={token}
                                onChange={(e) => setToken(e.target.value)}
                                className="input-field py-3 text-sm"
                                placeholder="Paste reset token"
                                required
                            />
                        </div>
                    )}

                    <div className="space-y-1.5">
                        <label htmlFor="new-password" className="block text-xs font-bold text-slate-600 uppercase tracking-wider">
                            New Password
                        </label>
                        <div className="relative">
                            <span className="absolute inset-y-0 left-0 flex items-center pl-3.5 text-slate-400">
                                <Lock size={16} aria-hidden="true" />
                            </span>
                            <input
                                id="new-password"
                                type={showPassword ? 'text' : 'password'}
                                value={newPassword}
                                onChange={(e) => setNewPassword(e.target.value)}
                                className="input-field pl-10 pr-10 py-3 text-sm"
                                placeholder="At least 8 characters"
                                minLength={8}
                                required
                            />
                            <button
                                type="button"
                                onClick={() => setShowPassword(!showPassword)}
                                className="absolute inset-y-0 right-0 flex items-center pr-3.5 text-slate-400 hover:text-slate-700"
                                aria-label={showPassword ? 'Hide password' : 'Show password'}
                            >
                                {showPassword ? <EyeOff size={16} /> : <Eye size={16} />}
                            </button>
                        </div>
                    </div>

                    <div className="space-y-1.5">
                        <label htmlFor="confirm-password" className="block text-xs font-bold text-slate-600 uppercase tracking-wider">
                            Confirm New Password
                        </label>
                        <input
                            id="confirm-password"
                            type={showPassword ? 'text' : 'password'}
                            value={confirmPassword}
                            onChange={(e) => setConfirmPassword(e.target.value)}
                            className="input-field py-3 text-sm"
                            placeholder="Re-enter new password"
                            minLength={8}
                            required
                        />
                    </div>

                    <button
                        type="submit"
                        disabled={loading}
                        className="btn-primary w-full py-3 disabled:opacity-50"
                    >
                        {loading ? <Loader2 size={18} className="animate-spin" aria-hidden="true" /> : null}
                        <span>{loading ? 'Updating Password...' : 'Update Password'}</span>
                    </button>
                </form>

                <div className="mt-6 text-center">
                    <Link to="/login" className="inline-flex items-center gap-1.5 text-xs text-[#0F766E] hover:text-[#115E59] font-semibold">
                        <ArrowLeft size={14} aria-hidden="true" /> Back to Sign In
                    </Link>
                </div>
            </div>
        </div>
    );
};

export default ResetPasswordPage;
