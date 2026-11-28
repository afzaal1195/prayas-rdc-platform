import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv } from 'vite'
import { VitePWA } from 'vite-plugin-pwa'
import type { Plugin } from 'vite'

// Content-Security-Policy for the BUILT app (not `npm run dev`, whose hot-reload needs inline
// scripts). It is a <meta> tag so it works on any static host; a host that can send real
// headers should send the same policy plus `frame-ancestors 'none'`, which a <meta> tag cannot do.
// When an hCaptcha site key is configured, hCaptcha's own domains are allowed in script-src,
// frame-src, style-src and connect-src (hCaptcha's documented requirement). Without a key
// (local dev) the policy stays as strict as before.
function cspPlugin(apiBase: string, captcha: boolean): Plugin {
  const hc = captcha ? ' https://hcaptcha.com https://*.hcaptcha.com' : '';
  const policy = [
    "default-src 'self'",
    `script-src 'self'${hc}`,
    `style-src 'self' 'unsafe-inline' https://fonts.googleapis.com${hc}`,
    "font-src 'self' https://fonts.gstatic.com",
    "img-src 'self' data:",
    `connect-src 'self' ${apiBase}${hc}`.trim(),
    ...(captcha ? [`frame-src${hc}`] : []),
    "object-src 'none'",
    "base-uri 'self'",
    "form-action 'self'",
  ].join('; ');
  return {
    name: 'prayas-csp',
    apply: 'build',
    transformIndexHtml(html) {
      return html.replace(
        '<head>',
        `<head>\n    <meta http-equiv="Content-Security-Policy" content="${policy}" />`,
      );
    },
  };
}

const proxy = {
  // Proxying keeps the frontend and backend on the same origin during
  // dev (both look like localhost:5173 to the browser), so the staff
  // session cookie is same-site -- avoids the SameSite/Secure
  // cross-origin cookie fragility that comes with calling a genuinely
  // different origin (localhost:8080) directly.
  '/api': { target: 'http://localhost:8080', changeOrigin: true },
  '/oauth2': { target: 'http://localhost:8080', changeOrigin: true },
  '/login': { target: 'http://localhost:8080', changeOrigin: true },
  '/logout': { target: 'http://localhost:8080', changeOrigin: true },
};

// https://vite.dev/config/
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), 'VITE_');
  return {
  plugins: [
    react(),
    cspPlugin(env.VITE_API_BASE_URL ?? '', Boolean(env.VITE_HCAPTCHA_SITE_KEY)),
    VitePWA({
      // Updates the cached app silently in the background on the next
      // visit, rather than interrupting the person with a "reload?"
      // prompt -- the right tradeoff for a simple public form.
      registerType: 'autoUpdate',
      // The installed app is the STAFF app. Schools use the public request
      // form in an ordinary browser tab, so the app opens straight at /staff
      // and is scoped to the staff area (which keeps "open in app" from
      // grabbing a school's tracking link on a staff laptop).
      manifest: {
        id: '/staff',
        name: 'PRAYAS Staff — IIT Hyderabad',
        short_name: 'PRAYAS Staff',
        description:
          'Staff dashboard for the PRAYAS campus tour programme at IIT Hyderabad: review requests, plan visits and manage approvals.',
        start_url: '/staff',
        scope: '/staff',
        display: 'standalone',
        background_color: '#FBF8F3',
        theme_color: '#1B2A41',
        icons: [
          { src: '/icon-192.png', sizes: '192x192', type: 'image/png' },
          { src: '/icon-512.png', sizes: '512x512', type: 'image/png' },
          {
            src: '/icon-maskable-512.png',
            sizes: '512x512',
            type: 'image/png',
            purpose: 'maskable',
          },
        ],
      },
      workbox: {
        // Precache the built app shell (JS/CSS/HTML/fonts/images) so the
        // app loads instantly on repeat visits. Actual form submission
        // still needs a live connection -- this isn't an offline-queueing
        // system, just a faster, installable shell.
        globPatterns: ['**/*.{js,css,html,svg,png,woff2}'],
        // By default the service worker answers EVERY page navigation with
        // the app shell, so the React app can load offline. These paths are
        // not React pages: they're served by the backend (Google sign-in,
        // sign-out, the API). Without this, clicking "Sign in with Google"
        // or "Log out" in a built/installed copy is swallowed by the shell
        // and ends up on the home page instead of reaching the backend.
        navigateFallbackDenylist: [/^\/oauth2/, /^\/login/, /^\/logout/, /^\/api/],
      },
    }),
  ],
  server: { proxy },
  preview: { proxy },
  };
})
