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
        <div className="min-h-screen flex items-center justify-center bg-slate-950 relative overflow-hidden">
            <div className="bg-slate-900 border border-slate-800 p-8 rounded-3xl shadow-2xl w-full max-w-md relative z-10">
                <div className="text-center mb-8">
                    <div className="inline-flex items-center justify-center bg-teal p-3.5 rounded-2xl text-white shadow-xl shadow-teal/20 mb-4">
                        <Droplet size={28} className="fill-current" />
                    </div>
                    <h1 className="text-2xl font-extrabold text-white tracking-tight">Choose New Password</h1>
                    <p className="text-slate-400 text-sm mt-1.5">Set a strong password (minimum 8 characters)</p>
                </div>

                {errorMsg && (
                    <div role="alert" className="mb-5 p-3.5 bg-red-950/40 border border-red-900/50 text-red-300 rounded-2xl text-center text-xs font-semibold">
                        {errorMsg}
                    </div>
                )}

                <form onSubmit={handleSubmit} className="space-y-4">
                    {!initialToken && (
                        <div className="space-y-1.5">
                            <label htmlFor="reset-token" className="block text-xs font-bold text-slate-400 uppercase tracking-wider">
                                Reset Token
                            </label>
                            <input
                                id="reset-token"
                                type="text"
                                value={token}
                                onChange={(e) => setToken(e.target.value)}
                                className="w-full px-4 py-3 border border-slate-800 rounded-xl bg-slate-950 text-slate-100 text-sm"
                                placeholder="Paste reset token"
                                required
                            />
                        </div>
                    )}

                    <div className="space-y-1.5">
                        <label htmlFor="new-password" className="block text-xs font-bold text-slate-400 uppercase tracking-wider">
                            New Password
                        </label>
                        <div className="relative">
                            <span className="absolute inset-y-0 left-0 flex items-center pl-3.5 text-slate-400">
                                <Lock size={16} />
                            </span>
                            <input
                                id="new-password"
                                type={showPassword ? 'text' : 'password'}
                                value={newPassword}
                                onChange={(e) => setNewPassword(e.target.value)}
                                className="w-full pl-10 pr-10 py-3 border border-slate-800 rounded-xl bg-slate-950 text-slate-100 text-sm"
                                placeholder="At least 8 characters"
                                minLength={8}
                                required
                            />
                            <button
                                type="button"
                                onClick={() => setShowPassword(!showPassword)}
                                className="absolute inset-y-0 right-0 flex items-center pr-3.5 text-slate-400 hover:text-slate-200"
                                aria-label={showPassword ? 'Hide password' : 'Show password'}
                            >
                                {showPassword ? <EyeOff size={16} /> : <Eye size={16} />}
                            </button>
                        </div>
                    </div>

                    <div className="space-y-1.5">
                        <label htmlFor="confirm-password" className="block text-xs font-bold text-slate-400 uppercase tracking-wider">
                            Confirm New Password
                        </label>
                        <input
                            id="confirm-password"
                            type={showPassword ? 'text' : 'password'}
                            value={confirmPassword}
                            onChange={(e) => setConfirmPassword(e.target.value)}
                            className="w-full px-4 py-3 border border-slate-800 rounded-xl bg-slate-950 text-slate-100 text-sm"
                            placeholder="Re-enter new password"
                            minLength={8}
                            required
                        />
                    </div>

                    <button
                        type="submit"
                        disabled={loading}
                        className="w-full bg-teal text-white py-3 rounded-xl hover:bg-teal-800 transition-all font-semibold flex items-center justify-center gap-2 disabled:opacity-50"
                    >
                        {loading ? <Loader2 size={18} className="animate-spin" /> : null}
                        <span>{loading ? 'Updating Password...' : 'Update Password'}</span>
                    </button>
                </form>

                <div className="mt-6 text-center">
                    <Link to="/login" className="inline-flex items-center gap-1.5 text-xs text-teal-400 hover:text-teal-300 font-semibold">
                        <ArrowLeft size={14} /> Back to Sign In
                    </Link>
                </div>
            </div>
        </div>
    );
};

export default ResetPasswordPage;
