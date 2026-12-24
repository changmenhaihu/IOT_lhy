import type { Directive } from 'vue'
import { useAuthStore } from '@/stores/auth'

export function hasPerm(perm: string): boolean {
  return useAuthStore().permList.includes(perm)
}

export function hasAnyPerm(perms: string[]): boolean {
  if (perms.length === 0) return true
  return useAuthStore().permList.some((p) => perms.includes(p))
}

export const vPerm: Directive<HTMLElement, string | string[]> = {
  mounted(el, binding) {
    const required = binding.value
    const ok = Array.isArray(required) ? hasAnyPerm(required) : hasPerm(required)
    if (!ok) {
      el.remove()
    }
  },
}
