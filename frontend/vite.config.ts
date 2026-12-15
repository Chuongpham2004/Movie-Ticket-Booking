import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';

// In development the API and Grafana come from the local Docker Compose gateway.
const gateway = 'http://localhost:8080';

export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/api': gateway,
      '/grafana': gateway,
    },
  },
  build: {
    // Files under assets/ have a hash in their name, so the web server caches them for good.
    assetsDir: 'assets',
  },
});
