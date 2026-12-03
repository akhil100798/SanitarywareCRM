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
        <div className="min-h-screen flex items-center justify-center bg-[#F8FAFC] px-4 py-12">
            <div className="bg-white border border-slate-200 p-8 rounded-2xl shadow-sm w-full max-w-md">
                <div className="text-center mb-8">
                    <div className="inline-flex items-center justify-center bg-[#0F766E] p-3.5 rounded-2xl text-white shadow-sm mb-4">
                        <Droplet size={28} className="fill-current" aria-hidden="true" />
                    </div>
                    <h1 className="text-2xl font-extrabold text-slate-900 tracking-tight">Reset Password</h1>
                    <p className="text-slate-600 text-sm mt-1.5">
                        Enter your registered account email to receive a reset link
                    </p>
                </div>

                {submitted ? (
                    <div role="status" className="p-5 bg-[#ECFDF5] border border-[#A7F3D0] rounded-2xl text-center space-y-3">
                        <CheckCircle2 size={28} className="mx-auto text-[#059669]" aria-hidden="true" />
                        <p className="text-sm text-[#065F46] font-medium">
                            If an account matches <span className="font-semibold">{email}</span>, a password reset link expiring in 30 minutes has been sent.
                        </p>
                    </div>
                ) : (
                    <form onSubmit={handleSubmit} className="space-y-5">
                        <div className="space-y-1.5">
                            <label htmlFor="reset-email" className="block text-xs font-bold text-slate-600 uppercase tracking-wider">
                                Email Address
                            </label>
                            <div className="relative">
                                <span className="absolute inset-y-0 left-0 flex items-center pl-3.5 text-slate-400">
                                    <Mail size={16} aria-hidden="true" />
                                </span>
                                <input
                                    id="reset-email"
                                    type="email"
                                    value={email}
                                    onChange={(e) => setEmail(e.target.value)}
                                    className="input-field pl-10 pr-4 py-3 text-sm"
                                    placeholder="name@company.com"
                                    required
                                />
                            </div>
                        </div>

                        <button
                            type="submit"
                            disabled={loading}
                            className="btn-primary w-full py-3 disabled:opacity-50"
                        >
                            {loading ? <Loader2 size={18} className="animate-spin" aria-hidden="true" /> : null}
                            <span>{loading ? 'Sending...' : 'Send Reset Link'}</span>
                        </button>
                    </form>
                )}

                <div className="mt-6 text-center">
                    <Link to="/login" className="inline-flex items-center gap-1.5 text-xs text-[#0F766E] hover:text-[#115E59] font-semibold">
                        <ArrowLeft size={14} aria-hidden="true" /> Back to Sign In
                    </Link>
                </div>
            </div>
        </div>
    );
};

export default ForgotPasswordPage;
