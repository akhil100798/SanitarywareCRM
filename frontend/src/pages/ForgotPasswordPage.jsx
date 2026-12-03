import { useState } from 'react';
import { Link } from 'react-router-dom';
import { authService } from '../services/authService';
import toast from 'react-hot-toast';
import { Droplet, Mail, Loader2, ArrowLeft, CheckCircle2 } from 'lucide-react';

const ForgotPasswordPage = () => {
    const [email, setEmail] = useState('');
    const [loading, setLoading] = useState(false);
    const [submitted, setSubmitted] = useState(false);

    const handleSubmit = async (e) => {
        e.preventDefault();
        setLoading(true);
        try {
            await authService.requestPasswordReset(email.trim());
            setSubmitted(true);
            toast.success('Check your inbox for reset instructions.');
        } catch (error) {
            toast.error(error.response?.data?.message || 'Unable to process reset request');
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
                    <h1 className="text-2xl font-extrabold text-white tracking-tight">Reset Password</h1>
                    <p className="text-slate-400 text-sm mt-1.5">
                        Enter your registered account email to receive a reset link
                    </p>
                </div>

                {submitted ? (
                    <div role="status" className="p-5 bg-emerald-950/40 border border-emerald-800/50 rounded-2xl text-center space-y-3">
                        <CheckCircle2 size={28} className="mx-auto text-emerald-400" />
                        <p className="text-sm text-emerald-200 font-medium">
                            If an account matches <span className="font-semibold">{email}</span>, a password reset link expiring in 30 minutes has been sent.
                        </p>
                    </div>
                ) : (
                    <form onSubmit={handleSubmit} className="space-y-5">
                        <div className="space-y-1.5">
                            <label htmlFor="reset-email" className="block text-xs font-bold text-slate-400 uppercase tracking-wider">
                                Email Address
                            </label>
                            <div className="relative">
                                <span className="absolute inset-y-0 left-0 flex items-center pl-3.5 text-slate-400">
                                    <Mail size={16} />
                                </span>
                                <input
                                    id="reset-email"
                                    type="email"
                                    value={email}
                                    onChange={(e) => setEmail(e.target.value)}
                                    className="w-full pl-10 pr-4 py-3 border border-slate-800 rounded-xl focus:outline-none focus:ring-2 focus:ring-teal/30 focus:border-teal bg-slate-950 text-slate-100 placeholder:text-slate-500 text-sm"
                                    placeholder="name@company.com"
                                    required
                                />
                            </div>
                        </div>

                        <button
                            type="submit"
                            disabled={loading}
                            className="w-full bg-teal text-white py-3 rounded-xl hover:bg-teal-800 transition-all font-semibold flex items-center justify-center gap-2 disabled:opacity-50"
                        >
                            {loading ? <Loader2 size={18} className="animate-spin" /> : null}
                            <span>{loading ? 'Sending...' : 'Send Reset Link'}</span>
                        </button>
                    </form>
                )}

                <div className="mt-6 text-center">
                    <Link to="/login" className="inline-flex items-center gap-1.5 text-xs text-teal-400 hover:text-teal-300 font-semibold">
                        <ArrowLeft size={14} /> Back to Sign In
                    </Link>
                </div>
            </div>
        </div>
    );
};

export default ForgotPasswordPage;
