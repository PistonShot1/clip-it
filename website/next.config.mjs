/** @type {import('next').NextConfig} */
const nextConfig = {
  /*
   * Store listings, the apps and support replies don't all spell these paths
   * the same way, so every common spelling lands on the real page.
   */
  async redirects() {
    return [
      { source: "/policy", destination: "/privacy", permanent: true },
      { source: "/privacy-policy", destination: "/privacy", permanent: true },
      { source: "/terms-of-service", destination: "/terms", permanent: true },
      { source: "/tos", destination: "/terms", permanent: true },
      { source: "/terms-and-conditions", destination: "/terms", permanent: true },
      { source: "/tnc", destination: "/terms", permanent: true },
      { source: "/help", destination: "/support", permanent: true },
      { source: "/contact", destination: "/support", permanent: true },
    ];
  },
};

export default nextConfig;
