import { Link } from 'react-router-dom';
import { ShieldAlert } from 'lucide-react';
import { useAuthStore } from '../store/authStore';

const UnauthorizedPage = () => {
    const user = useAuthStore((state) => state.user);
    const homePath = user?.role === 'SUPER_ADMIN' ? '/platform/stores' : '/dashboard';
    const homeLabel = user?.role === 'SUPER_ADMIN' ? 'Back to platform stores' : 'Back to dashboard';

    return (
        <div className="flex min-h-[60vh] items-center justify-center">
            <div className="card-container max-w-lg text-center">
                <div className="mx-auto mb-5 flex h-14 w-14 items-center justify-center rounded-2xl bg-red-50 text-red-500">
                    <ShieldAlert size={28} />
                </div>
                <h1 className="text-2xl font-bold text-slate-900">Access denied</h1>
                <p className="mt-2 text-slate-500">{'You don\u2019t have access to this page.'}</p>
                <Link to={homePath} className="btn-primary mt-6 inline-flex">
                    {homeLabel}
                </Link>
            </div>
        </div>
    );
};

export default UnauthorizedPage;
