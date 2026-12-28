export function profileInitials(name: string | null | undefined, email: string | null | undefined): string {
  const cleanedName = name?.trim() ?? ''
  const parts = cleanedName.split(/\s+/).filter(Boolean)
  if (!cleanedName.includes('@') && parts.length >= 2) {
    return (Array.from(parts[0])[0] + Array.from(parts[parts.length - 1])[0]).toLocaleUpperCase()
  }
  return Array.from((email ?? '').trim().split('@')[0]).slice(0, 2).join('').toLocaleUpperCase()
}
