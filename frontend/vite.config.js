import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import path from 'path'

export default defineConfig({
    plugins: [react()],
    resolve: {
        alias: {
            '@': path.resolve(__dirname, './src'),
        },
    },
    build: {
        rollupOptions: {
            output: {
                manualChunks(id) {
                    if (!id.includes('node_modules')) return undefined;
                    if (id.includes('@sentry')) return 'vendor-sentry';
                    if (id.includes('react-router') || id.includes('@remix-run')) return 'vendor-router';
                    if (id.includes('lucide-react')) return 'vendor-icons';
                    if (id.includes('react-dom') || id.includes('scheduler') || /[/\\]react[/\\]/.test(id)) return 'vendor-react';
                    if (id.includes('axios') || id.includes('zustand') || id.includes('react-hot-toast')) return 'vendor-state';
                    return 'vendor';
                },
            },
        },
    },
    server: {
        port: 5173,
        proxy: {
            '/api': {
                target: process.env.VITE_API_TARGET || 'http://localhost:8081',
                changeOrigin: true,
            },
        },
    },
})
