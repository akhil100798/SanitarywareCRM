import { useState } from 'react';
import { useNavigate, Link } from 'react-router-dom';
import { useAuthStore } from '../store/authStore';
import toast from 'react-hot-toast';
import { Droplet, Lock, User, Loader2, Eye, EyeOff, ShieldCheck } from 'lucide-react';

const LoginPage = () => {
    const [username, setUsername] = useState('');
    const [password, setPassword] = useState('');
    const [showPassword, setShowPassword] = useState(false);
    const [challengeToken, setChallengeToken] = useState(null);
    const [totpCode, setTotpCode] = useState('');
    const [wakingUp, setWakingUp] = useState(false);
    const [errorMsg, setErrorMsg] = useState('');
    const [loading, setLoading] = useState(false);
    const navigate = useNavigate();
    const login = useAuthStore((state) => state.login);
    const verifyTwoFactor = useAuthStore((state) => state.verifyTwoFactor);

    const handleSubmit = async (e) => {
        e.preventDefault();
        setLoading(true);
        setErrorMsg('');
        setWakingUp(false);

        try {
            if (challengeToken) {
                const verified = await verifyTwoFactor(challengeToken, totpCode.trim());
                toast.success('Welcome back!');
                navigate(verified?.role === 'SUPER_ADMIN' ? '/platform/stores' : '/dashboard');
                return;
            }

            const result = await login(username, password, {
                onSlowWakeup: (slow) => setWakingUp(Boolean(slow)),
            });

            if (result?.requiresTwoFactor && result?.challengeToken) {
                setChallengeToken(result.challengeToken);
                setTotpCode('');
                return;
            }

            toast.success('Welcome back!');
            navigate(result?.role === 'SUPER_ADMIN' ? '/platform/stores' : '/dashboard');
        } catch (error) {
            const msg = error.response?.data?.message || 'Invalid username or password';
            setErrorMsg(msg);
            toast.error(msg);
        } finally {
            setLoading(false);
            setWakingUp(false);
        }
    };

    return (
        <div className="min-h-screen flex items-center justify-center bg-[#F8FAFC] px-4 py-12">
            <div className="bg-white border border-slate-200 p-8 rounded-2xl shadow-sm w-full max-w-md transition-all duration-300">
                <div className="text-center mb-8">
                    <div className="inline-flex items-center justify-center bg-[#0F766E] p-3.5 rounded-2xl text-white shadow-sm mb-4">
                        <Droplet size={28} className="fill-current" aria-hidden="true" />
                    </div>
                    <h1 className="text-2xl font-extrabold text-slate-900 tracking-tight">HydroSleek CRM</h1>
                    <p className="text-slate-600 text-sm mt-1.5">
                        {challengeToken
                            ? 'Enter the 6-digit code from your authenticator app'
                            : 'Sign in to manage sanitaryware records'}
                    </p>
                </div>

                {errorMsg && (
                    <div role="alert" aria-live="polite" className="error-message mb-6 p-3.5 bg-[#FEF2F2] border border-[#FECACA] text-[#DC2626] rounded-xl text-center text-xs font-semibold">
                        {errorMsg}
                    </div>
                )}

                {loading && wakingUp && (
                    <div role="status" aria-live="polite" className="mb-6 p-3.5 bg-[#FFFBEB] border border-[#FDE68A] text-[#D97706] rounded-xl text-center text-xs font-semibold">
                        Waking up backend server, please wait...
                    </div>
                )}

                <form onSubmit={handleSubmit} className="space-y-5">
                    {challengeToken ? (
                        <div className="space-y-2">
                            <label htmlFor="totpCode" className="block text-xs font-bold text-slate-600 uppercase tracking-wider">
                                6-Digit Authenticator Code
                            </label>
                            <div className="relative">
                                <span className="absolute inset-y-0 left-0 flex items-center pl-3.5 text-slate-400">
                                    <ShieldCheck size={16} aria-hidden="true" />
                                </span>
                                <input
                                    id="totpCode"
                                    type="text"
                                    inputMode="numeric"
                                    pattern="\d{6}"
                                    maxLength={6}
                                    value={totpCode}
                                    onChange={(e) => setTotpCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
                                    className="input-field pl-10 pr-4 py-3 tracking-widest text-center text-base font-mono"
                                    placeholder="000000"
                                    required
                                />
                            </div>
                        </div>
                    ) : (
                        <>
                            <div className="space-y-1.5">
                                <label htmlFor="username" className="block text-xs font-bold text-slate-600 uppercase tracking-wider">
                                    Username
                                </label>
                                <div className="relative">
                                    <span className="absolute inset-y-0 left-0 flex items-center pl-3.5 text-slate-400">
                                        <User size={16} aria-hidden="true" />
                                    </span>
                                    <input
                                        id="username"
                                        type="text"
                                        name="username"
                                        autoComplete="username"
                                        value={username}
                                        onChange={(e) => setUsername(e.target.value)}
                                        className="input-field pl-10 pr-4 py-3 text-sm"
                                        placeholder="Enter your username"
                                        required
                                    />
                                </div>
                            </div>

                            <div className="space-y-1.5">
                                <div className="flex items-center justify-between">
                                    <label htmlFor="password" className="block text-xs font-bold text-slate-600 uppercase tracking-wider">
                                        Password
                                    </label>
                                    <Link to="/forgot-password" className="text-xs text-[#0F766E] hover:text-[#115E59] font-semibold">
                                        Forgot password?
                                    </Link>
                                </div>
                                <div className="relative">
                                    <span className="absolute inset-y-0 left-0 flex items-center pl-3.5 text-slate-400">
                                        <Lock size={16} aria-hidden="true" />
                                    </span>
                                    <input
                                        id="password"
                                        type={showPassword ? 'text' : 'password'}
                                        name="password"
                                        autoComplete="current-password"
                                        value={password}
                                        onChange={(e) => setPassword(e.target.value)}
                                        className="input-field pl-10 pr-10 py-3 text-sm"
                                        placeholder="Enter your password"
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
                        </>
                    )}

                    <button
                        type="submit"
                        disabled={loading}
                        className="btn-primary w-full py-3 mt-2 disabled:opacity-50 disabled:cursor-not-allowed"
                    >
                        {loading ? (
                            <>
                                <Loader2 size={18} className="animate-spin" aria-hidden="true" />
                                <span>{challengeToken ? 'Verifying...' : 'Signing in...'}</span>
                            </>
                        ) : (
                            challengeToken ? 'Verify Code' : 'Sign In'
                        )}
                    </button>

                    {challengeToken && (
                        <button
                            type="button"
                            onClick={() => {
                                setChallengeToken(null);
                                setTotpCode('');
                                setErrorMsg('');
                            }}
                            className="w-full text-xs text-slate-500 hover:text-slate-800 py-1.5 font-medium"
                        >
                            Back to username sign in
                        </button>
                    )}
                </form>

                <p className="mt-8 text-center text-xs text-slate-500 font-medium">
                    Don&apos;t have an account?{' '}
                    <Link to="/register" className="text-[#0F766E] font-bold hover:text-[#115E59] transition-colors">
                        Register
                    </Link>
                </p>
            </div>
        </div>
    );
};

export default LoginPage;
