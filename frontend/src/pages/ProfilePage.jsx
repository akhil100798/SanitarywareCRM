import { useState, useEffect } from 'react';
import { useAuthStore } from '../store/authStore';
import { authService } from '../services/authService';
import toast from 'react-hot-toast';
import { User, Mail, Phone, Lock, Save, Eye, EyeOff, ShieldCheck, KeyRound } from 'lucide-react';

const ProfilePage = () => {
    const { user, setUser } = useAuthStore();
    const [loading, setLoading] = useState(false);
    const [totpSetup, setTotpSetup] = useState(null);
    const [totpCode, setTotpCode] = useState('');
    const [totpBusy, setTotpBusy] = useState(false);
    const [showCurrentPassword, setShowCurrentPassword] = useState(false);
    const [showNewPassword, setShowNewPassword] = useState(false);
    const [showConfirmPassword, setShowConfirmPassword] = useState(false);
    const [formData, setFormData] = useState({
        fullName: '',
        email: '',
        phoneNumber: '',
        currentPassword: '',
        newPassword: '',
        confirmPassword: ''
    });

    useEffect(() => {
        if (user) {
            setFormData(prev => ({
                ...prev,
                fullName: user.fullName || '',
                email: user.email || '',
                phoneNumber: user.phoneNumber || ''
            }));
        }
    }, [user]);

    const handleChange = (e) => {
        const { name, value } = e.target;
        setFormData(prev => ({ ...prev, [name]: value }));
    };

    const handleSubmit = async (e) => {
        e.preventDefault();

        if (formData.newPassword && formData.newPassword !== formData.confirmPassword) {
            toast.error("New passwords don't match");
            return;
        }

        try {
            setLoading(true);
            const updateData = {
                fullName: formData.fullName,
                email: formData.email,
                phoneNumber: formData.phoneNumber,
                currentPassword: formData.currentPassword,
                newPassword: formData.newPassword
            };

            const response = await authService.updateProfile(updateData);

            // Update local state and storage
            const updatedUser = {
                ...user,
                fullName: response.data.fullName,
                email: response.data.email,
                phoneNumber: response.data.phoneNumber // Ensure we capture phone if returned
            };

            // Update store
            setUser(updatedUser);

            toast.success('Profile updated successfully');

            // Clear password fields
            setFormData(prev => ({
                ...prev,
                currentPassword: '',
                newPassword: '',
                confirmPassword: ''
            }));

        } catch (error) {
            toast.error(error.response?.data?.message || 'Failed to update profile');
        } finally {
            setLoading(false);
        }
    };

    return (
        <div className="max-w-2xl mx-auto space-y-6">
            <h1 className="text-2xl font-bold text-gray-900">My Profile</h1>

            <div className="bg-white rounded-xl shadow-sm border border-gray-100 overflow-hidden">
                <div className="p-6 border-b border-gray-100 flex items-center space-x-4 bg-gray-50">
                    <div className="w-16 h-16 rounded-full bg-blue-600 flex items-center justify-center text-white text-2xl font-bold">
                        {user?.fullName?.charAt(0) || 'U'}
                    </div>
                    <div>
                        <h2 className="text-xl font-bold text-gray-900">{user?.fullName}</h2>
                        <p className="text-gray-500">{user?.role}</p>
                    </div>
                </div>

                <form onSubmit={handleSubmit} className="p-6 space-y-6">
                    <div className="space-y-4">
                        <h3 className="text-lg font-medium text-gray-900">Personal Information</h3>

                        <div className="space-y-2">
                            <label className="text-sm font-medium text-gray-700 flex items-center gap-2">
                                <User size={16} /> Full Name
                            </label>
                            <input
                                type="text"
                                name="fullName"
                                required
                                className="w-full px-4 py-2 border border-gray-200 rounded-lg focus:ring-2 focus:ring-blue-500 outline-none"
                                value={formData.fullName}
                                onChange={handleChange}
                            />
                        </div>

                        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                            <div className="space-y-2">
                                <label className="text-sm font-medium text-gray-700 flex items-center gap-2">
                                    <Mail size={16} /> Email
                                </label>
                                <input
                                    type="email"
                                    name="email"
                                    required
                                    className="w-full px-4 py-2 border border-gray-200 rounded-lg focus:ring-2 focus:ring-blue-500 outline-none"
                                    value={formData.email}
                                    onChange={handleChange}
                                />
                            </div>
                            <div className="space-y-2">
                                <label className="text-sm font-medium text-gray-700 flex items-center gap-2">
                                    <Phone size={16} /> Phone Number
                                </label>
                                <input
                                    type="tel"
                                    name="phoneNumber"
                                    className="w-full px-4 py-2 border border-gray-200 rounded-lg focus:ring-2 focus:ring-blue-500 outline-none"
                                    value={formData.phoneNumber}
                                    onChange={handleChange}
                                />
                            </div>
                        </div>
                    </div>

                    <hr className="border-gray-100" />

                    <div className="space-y-4">
                        <h3 className="text-lg font-medium text-gray-900">Change Password</h3>
                        <p className="text-sm text-gray-500">Leave blank if you don't want to change your password.</p>

                        <div className="space-y-2">
                            <label className="text-sm font-medium text-gray-700 flex items-center gap-2">
                                <Lock size={16} /> Current Password
                            </label>
                            <div className="relative">
                                <input
                                    type={showCurrentPassword ? "text" : "password"}
                                    name="currentPassword"
                                    autoComplete="current-password"
                                    className="w-full px-4 pr-10 py-2 border border-gray-200 rounded-lg focus:ring-2 focus:ring-blue-500 outline-none"
                                    value={formData.currentPassword}
                                    onChange={handleChange}
                                    placeholder="Required only if changing password"
                                />
                                <button
                                    type="button"
                                    onClick={() => setShowCurrentPassword(!showCurrentPassword)}
                                    className="absolute inset-y-0 right-0 flex items-center pr-3 text-gray-400 hover:text-gray-600"
                                    aria-label={showCurrentPassword ? "Hide password" : "Show password"}
                                >
                                    {showCurrentPassword ? <EyeOff size={16} /> : <Eye size={16} />}
                                </button>
                            </div>
                        </div>

                        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                            <div className="space-y-2">
                                <label className="text-sm font-medium text-gray-700">New Password</label>
                                <div className="relative">
                                    <input
                                        type={showNewPassword ? "text" : "password"}
                                        name="newPassword"
                                        autoComplete="new-password"
                                        className="w-full px-4 pr-10 py-2 border border-gray-200 rounded-lg focus:ring-2 focus:ring-blue-500 outline-none"
                                        value={formData.newPassword}
                                        onChange={handleChange}
                                    />
                                    <button
                                        type="button"
                                        onClick={() => setShowNewPassword(!showNewPassword)}
                                        className="absolute inset-y-0 right-0 flex items-center pr-3 text-gray-400 hover:text-gray-600"
                                        aria-label={showNewPassword ? "Hide password" : "Show password"}
                                    >
                                        {showNewPassword ? <EyeOff size={16} /> : <Eye size={16} />}
                                    </button>
                                </div>
                            </div>
                            <div className="space-y-2">
                                <label className="text-sm font-medium text-gray-700">Confirm New Password</label>
                                <div className="relative">
                                    <input
                                        type={showConfirmPassword ? "text" : "password"}
                                        name="confirmPassword"
                                        autoComplete="new-password"
                                        className="w-full px-4 pr-10 py-2 border border-gray-200 rounded-lg focus:ring-2 focus:ring-blue-500 outline-none"
                                        value={formData.confirmPassword}
                                        onChange={handleChange}
                                    />
                                    <button
                                        type="button"
                                        onClick={() => setShowConfirmPassword(!showConfirmPassword)}
                                        className="absolute inset-y-0 right-0 flex items-center pr-3 text-gray-400 hover:text-gray-600"
                                        aria-label={showConfirmPassword ? "Hide password" : "Show password"}
                                    >
                                        {showConfirmPassword ? <EyeOff size={16} /> : <Eye size={16} />}
                                    </button>
                                </div>
                            </div>
                        </div>
                    </div>

                    <div className="pt-4">
                        <button
                            type="submit"
                            disabled={loading}
                            className="w-full flex items-center justify-center space-x-2 bg-blue-600 hover:bg-blue-700 text-white px-8 py-3 rounded-lg transition-colors disabled:opacity-50 font-medium"
                        >
                            <Save size={20} />
                            <span>{loading ? 'Updating Profile...' : 'Save Changes'}</span>
                        </button>
                    </div>
                </form>
            </div>

            {user?.role === 'ADMIN' && (
                <div className="bg-white rounded-xl shadow-sm border border-gray-100 p-6 space-y-4">
                    <div className="flex items-center justify-between">
                        <div className="flex items-center gap-3">
                            <ShieldCheck size={22} className="text-teal-700" />
                            <div>
                                <h3 className="text-lg font-semibold text-gray-900">Two-Factor Authentication (TOTP)</h3>
                                <p className="text-sm text-gray-500">Optional authenticator app protection for ADMIN logins.</p>
                            </div>
                        </div>
                        <span className={`px-3 py-1 rounded-full text-xs font-semibold ${user?.totpEnabled ? 'bg-emerald-100 text-emerald-800' : 'bg-slate-100 text-slate-700'}`}>
                            {user?.totpEnabled ? 'Enabled' : 'Disabled'}
                        </span>
                    </div>

                    {!user?.totpEnabled && !totpSetup && (
                        <button
                            type="button"
                            disabled={totpBusy}
                            onClick={async () => {
                                try {
                                    setTotpBusy(true);
                                    const data = await authService.setupTwoFactor();
                                    setTotpSetup(data);
                                    setTotpCode('');
                                } catch (err) {
                                    toast.error(err.response?.data?.message || 'Unable to start 2FA setup');
                                } finally {
                                    setTotpBusy(false);
                                }
                            }}
                            className="inline-flex items-center gap-2 px-4 py-2 bg-teal-700 hover:bg-teal-800 text-white rounded-lg text-sm font-medium disabled:opacity-50"
                        >
                            <KeyRound size={16} />
                            <span>Set Up Authenticator 2FA</span>
                        </button>
                    )}

                    {totpSetup && !user?.totpEnabled && (
                        <div className="p-4 bg-slate-50 border border-slate-200 rounded-lg space-y-3">
                            <p className="text-xs text-slate-700 font-medium">
                                Add this secret key to Google Authenticator, 1Password, or Authy, then enter the 6-digit code below:
                            </p>
                            <div className="p-2.5 bg-white border border-slate-200 rounded font-mono text-xs break-all select-all text-slate-900">
                                Secret: {totpSetup.secret}
                            </div>
                            <div className="flex flex-wrap gap-2 items-center">
                                <input
                                    type="text"
                                    inputMode="numeric"
                                    maxLength={6}
                                    value={totpCode}
                                    onChange={(e) => setTotpCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
                                    placeholder="6-digit code"
                                    aria-label="TOTP verification code"
                                    className="px-3 py-2 border border-gray-300 rounded-lg font-mono text-sm w-40"
                                />
                                <button
                                    type="button"
                                    disabled={totpBusy || totpCode.length !== 6}
                                    onClick={async () => {
                                        try {
                                            setTotpBusy(true);
                                            await authService.enableTwoFactor(totpCode);
                                            const updated = { ...user, totpEnabled: true };
                                            setUser(updated);
                                            sessionStorage.setItem('user', JSON.stringify(updated));
                                            setTotpSetup(null);
                                            setTotpCode('');
                                            toast.success('2FA enabled');
                                        } catch (err) {
                                            toast.error(err.response?.data?.message || 'Invalid verification code');
                                        } finally {
                                            setTotpBusy(false);
                                        }
                                    }}
                                    className="px-4 py-2 bg-emerald-700 hover:bg-emerald-800 text-white rounded-lg text-sm font-medium disabled:opacity-50"
                                >
                                    Verify & Enable
                                </button>
                            </div>
                        </div>
                    )}

                    {user?.totpEnabled && (
                        <div className="flex flex-wrap gap-2 items-center">
                            <input
                                type="text"
                                inputMode="numeric"
                                maxLength={6}
                                value={totpCode}
                                onChange={(e) => setTotpCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
                                placeholder="Current 6-digit code"
                                aria-label="Current TOTP code to disable"
                                className="px-3 py-2 border border-gray-300 rounded-lg font-mono text-sm w-44"
                            />
                            <button
                                type="button"
                                disabled={totpBusy || totpCode.length !== 6}
                                onClick={async () => {
                                    try {
                                        setTotpBusy(true);
                                        await authService.disableTwoFactor(totpCode);
                                        const updated = { ...user, totpEnabled: false };
                                        setUser(updated);
                                        sessionStorage.setItem('user', JSON.stringify(updated));
                                        setTotpCode('');
                                        toast.success('2FA disabled');
                                    } catch (err) {
                                        toast.error(err.response?.data?.message || 'Invalid verification code');
                                    } finally {
                                        setTotpBusy(false);
                                    }
                                }}
                                className="px-4 py-2 bg-red-600 hover:bg-red-700 text-white rounded-lg text-sm font-medium disabled:opacity-50"
                            >
                                Disable 2FA
                            </button>
                        </div>
                    )}
                </div>
            )}
        </div>
    );
};

export default ProfilePage;
