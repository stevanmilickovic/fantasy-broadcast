import type { BillingPlan, RegistrationPlan } from './types'

export const monthlyPlanPrice: Record<RegistrationPlan, string> = {
  FREE: '€0',
  STANDARD: '€6.99',
  AI_BROADCASTER: '€19.99',
}

export function readBillingPlan(value: string | null): BillingPlan | null {
  return value === 'STANDARD' || value === 'AI_BROADCASTER' ? value : null
}

export function readRegistrationPlan(value: string | null): RegistrationPlan | null {
  return value === 'FREE' ? 'FREE' : readBillingPlan(value)
}
