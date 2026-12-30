
import { defineConfig, type ProxyOptions } from 'vite'
import type { ClientRequest, IncomingMessage } from 'node:http'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

const createBackendProxy = (): ProxyOptions => ({
  target: 'http://localhost:8080',
  changeOrigin: true,
  xfwd: true,

  configure: (proxy) => {
    proxy.on(
      'proxyReq',
      (proxyReq: ClientRequest, req: IncomingMessage) => {
        const forwardedProto = req.headers['x-forwarded-proto']
        const forwardedHost = req.headers['x-forwarded-host']

        if (forwardedProto) {
          proxyReq.setHeader('X-Forwarded-Proto', forwardedProto)
        }

        if (forwardedHost) {
          proxyReq.setHeader('X-Forwarded-Host', forwardedHost)
        } else if (req.headers.host) {
          proxyReq.setHeader('X-Forwarded-Host', req.headers.host)
        }
      },
    )
  },
})

export default defineConfig({
  plugins: [react(), tailwindcss()],

  server: {
    host: '0.0.0.0',

    proxy: {
      '/api': createBackendProxy(),
      '/oauth2': createBackendProxy(),
      '/login': createBackendProxy(),
      '/logout': createBackendProxy(),
    },
  },
})
