export function limitDecimalPlaces(value: string, maximumFractionDigits = 2): string {
  const normalized = value.replace(',', '.')
  const separatorIndex = normalized.indexOf('.')
  if (separatorIndex < 0) return normalized
  const integerPart = normalized.slice(0, separatorIndex)
  const fractionPart = normalized.slice(separatorIndex + 1).replace(/\./g, '')
  return `${integerPart}.${fractionPart.slice(0, maximumFractionDigits)}`
}
