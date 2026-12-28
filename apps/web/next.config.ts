import type { NextConfig } from 'next';

const nextConfig: NextConfig = {
  reactStrictMode: true,
  poweredByHeader: false,
  // Local Windows builds use next start. Docker builds on Linux need the standalone bundle.
  ...(process.platform === 'win32' ? {} : { output: 'standalone' as const }),
  images: {
    unoptimized: true,
  },
};

export default nextConfig;
