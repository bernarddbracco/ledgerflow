import routes from './contracts/portfolio-api.json'

export function portfolioRoute(name: keyof typeof routes, values: Record<string, string>) {
  return routes[name].path.replace(/\{(\w+)\}/g, (_, key: string) => {
    if (!values[key]) throw new Error(`Missing route parameter: ${key}`)
    return encodeURIComponent(values[key])
  })
}
