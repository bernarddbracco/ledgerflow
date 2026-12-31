const configuredVersion = import.meta.env.VITE_APP_VERSION?.trim()
const configuredCommit = import.meta.env.VITE_GIT_COMMIT?.trim()

export const APP_VERSION = configuredVersion || '1.00-dev'
export const APP_COMMIT = configuredCommit ? configuredCommit.slice(0, 7) : 'local'
export const APP_ENVIRONMENT =
  import.meta.env.VITE_APP_ENV === 'production' ? 'Production environment' : 'Development environment'
