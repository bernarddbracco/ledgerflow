const configuredVersion = import.meta.env.VITE_APP_VERSION?.trim()
const configuredCommit = import.meta.env.VITE_GIT_COMMIT?.trim()
const configuredEnvironment = import.meta.env.VITE_APP_ENV?.trim().toLowerCase()

export const APP_VERSION = configuredVersion || '1.00-dev'
export const APP_COMMIT = configuredCommit ? configuredCommit.slice(0, 7) : 'local'
export const APP_ENVIRONMENT =
  configuredEnvironment === 'production'
    ? 'Production environment'
    : configuredEnvironment === 'staging'
      ? 'Homologation environment'
      : 'Development environment'
