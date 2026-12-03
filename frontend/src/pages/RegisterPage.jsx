import { useState } from 'react';
import { useNavigate, Link } from 'react-router-dom';
import { authService } from '../services/authService';
import toast from 'react-hot-toast';
import { Droplet, Lock, User, Mail, Phone, Loader2 } from 'lucide-react';

const RegisterPage = () => {
    const [formData, setFormData] = useState({
        username: '',
        email: '',
        password: '',
        fullName: '',
        phoneNumber: '',
    });
    const [loading, setLoading] = useState(false);
    const navigate = useNavigate();

    const handleChange = (e) => {
        const { name, value } = e.target;
        setFormData(prev => ({
            ...prev,
            [name]: value
        }));
    };

    const handleSubmit = async (e) => {
        e.preventDefault();
        setLoading(true);

        try {
            await authService.register(formData);
            toast.success('Registration successful! Please sign in.');
            navigate('/login');
        } catch (error) {
            toast.error(error.response?.data?.message || 'Registration failed');
        } finally {
            setLoading(false);
        }
    };

    return (
        <div className="min-h-screen flex items-center justify-center bg-[#F8FAFC] py-12 px-4 sm:px-6 lg:px-8">
            <div className="bg-white border border-slate-200 p-8 rounded-2xl shadow-sm w-full max-w-md transition-all duration-300">
                <div className="text-center mb-8">
                    <div className="inline-flex items-center justify-center bg-[#0F766E] p-3.5 rounded-2xl text-white shadow-sm mb-4">
                        <Droplet size={28} className="fill-current" aria-hidden="true" />
                    </div>
                    <h1 className="text-2xl font-extrabold text-slate-900 tracking-tight">Create Account</h1>
                    <p className="text-slate-600 text-sm mt-1.5">Join HydroSleek Sanitaryware CRM</p>
                </div>

                <form onSubmit={handleSubmit} className="space-y-4">
                    {/* Full Name */}
                    <div className="space-y-1.5">
                        <label htmlFor="reg-fullname" className="block text-xs font-bold text-slate-600 uppercase tracking-wider">
                            Full Name
                        </label>
                        <div className="relative">
                            <span className="absolute inset-y-0 left-0 flex items-center pl-3.5 text-slate-400">
                                <User size={16} aria-hidden="true" />
                            </span>
                            <input
                                id="reg-fullname"
                                name="fullName"
                                type="text"
                                autoComplete="name"
                                value={formData.fullName}
                                onChange={handleChange}
                                className="input-field pl-10 pr-4 py-2.5 text-sm"
                                placeholder="John Doe"
                                required
                            />
                        </div>
                    </div>

                    {/* Username */}
                    <div className="space-y-1.5">
                        <label htmlFor="reg-username" className="block text-xs font-bold text-slate-600 uppercase tracking-wider">
                            Username
                        </label>
                        <div className="relative">
                            <span className="absolute inset-y-0 left-0 flex items-center pl-3.5 text-slate-400">
                                <User size={16} aria-hidden="true" />
                            </span>
                            <input
                                id="reg-username"
                                name="username"
                                type="text"
                                autoComplete="username"
                                value={formData.username}
                                onChange={handleChange}
                                className="input-field pl-10 pr-4 py-2.5 text-sm"
                                placeholder="johndoe"
                                required
                            />
                        </div>
                    </div>

                    {/* Email */}
                    <div className="space-y-1.5">
                        <label htmlFor="reg-email" className="block text-xs font-bold text-slate-600 uppercase tracking-wider">
                            Email Address
                        </label>
                        <div className="relative">
                            <span className="absolute inset-y-0 left-0 flex items-center pl-3.5 text-slate-400">
                                <Mail size={16} aria-hidden="true" />
                            </span>
                            <input
                                id="reg-email"
                                name="email"
                                type="email"
                                autoComplete="email"
                                value={formData.email}
                                onChange={handleChange}
                                className="input-field pl-10 pr-4 py-2.5 text-sm"
                                placeholder="john@example.com"
                                required
                            />
                        </div>
                    </div>

                    {/* Phone Number */}
                    <div className="space-y-1.5">
                        <label htmlFor="reg-phone" className="block text-xs font-bold text-slate-600 uppercase tracking-wider">
                            Phone Number
                        </label>
                        <div className="relative">
                            <span className="absolute inset-y-0 left-0 flex items-center pl-3.5 text-slate-400">
                                <Phone size={16} aria-hidden="true" />
                            </span>
                            <input
                                id="reg-phone"
                                name="phoneNumber"
                                type="text"
                                autoComplete="tel"
                                value={formData.phoneNumber}
                                onChange={handleChange}
                                className="input-field pl-10 pr-4 py-2.5 text-sm"
                                placeholder="9000000000"
                            />
                        </div>
                    </div>

                    {/* Password */}
                    <div className="space-y-1.5">
                        <label htmlFor="reg-password" className="block text-xs font-bold text-slate-600 uppercase tracking-wider">
                            Password
                        </label>
                        <div className="relative">
                            <span className="absolute inset-y-0 left-0 flex items-center pl-3.5 text-slate-400">
                                <Lock size={16} aria-hidden="true" />
                            </span>
                            <input
                                id="reg-password"
                                name="password"
                                type="password"
                                autoComplete="new-password"
                                value={formData.password}
                                onChange={handleChange}
                                className="input-field pl-10 pr-4 py-2.5 text-sm"
                                placeholder="At least 6 characters"
                                required
                                minLength={6}
                            />
                        </div>
                    </div>

                    <button
                        type="submit"
                        disabled={loading}
                        className="btn-primary w-full py-3 mt-4 disabled:opacity-50 disabled:cursor-not-allowed"
                    >
                        {loading ? (
                            <>
                                <Loader2 size={18} className="animate-spin" aria-hidden="true" />
                                <span>Creating Account...</span>
                            </>
                        ) : (
                            'Register'
                        )}
                    </button>
                </form>

                <p className="mt-8 text-center text-xs text-slate-500 font-medium">
                    Already have an account?{' '}
                    <Link to="/login" className="text-[#0F766E] font-bold hover:text-[#115E59] transition-colors">
                        Sign In
                    </Link>
                </p>
            </div>
        </div>
    );
};

export default RegisterPage;
