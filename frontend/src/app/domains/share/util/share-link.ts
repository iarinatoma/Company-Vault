import { HttpErrorResponse } from '@angular/common/http';

/** One choice for how long a new link opens; the backend allows 5 minutes to 7 days. */
export interface ExpiryOption {
  readonly minutes: number;
  readonly label: string;
}

export const DEFAULT_EXPIRY_MINUTES = 24 * 60;

/** How often a new link may be opened; the backend allows 1 to 10 views. */
export const VIEW_OPTIONS: readonly number[] = [1, 2, 3, 5, 10];

export function expiryOptions(): readonly ExpiryOption[] {
  return [
    { minutes: 15, label: $localize`:@@share.expiry.15m:15 minutes` },
    { minutes: 60, label: $localize`:@@share.expiry.1h:1 hour` },
    { minutes: 24 * 60, label: $localize`:@@share.expiry.1d:1 day` },
    { minutes: 7 * 24 * 60, label: $localize`:@@share.expiry.7d:7 days` },
  ];
}

/**
 * The address to send: the token sits in the fragment (after `#`), which browsers never send to a
 * server, so it cannot end up in any access log.
 */
export function shareLinkUrl(origin: string, token: string): string {
  return `${origin}/share#${token}`;
}

/** The token of an opened link, or null if the fragment is missing or empty. */
export function tokenFromFragment(fragment: string | null | undefined): string | null {
  const token = fragment?.trim() ?? '';
  return token === '' ? null : token;
}

export function describeShareError(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    const code = (error.error as { code?: string } | null)?.code;
    switch (code) {
      case 'SECRET_NOT_FOUND':
        return $localize`:@@share.err.secretNotFound:This secret no longer exists.`;
      case 'SHARE_LINK_NOT_FOUND':
        return $localize`:@@share.err.linkNotFound:This link no longer exists.`;
      case 'FORBIDDEN':
        return $localize`:@@share.err.forbidden:Only people who can manage this vault can share its secrets.`;
      case 'VALIDATION_FAILED':
        return $localize`:@@share.err.validation:Please check how long the link is valid and how often it can be opened.`;
      case 'RATE_LIMIT_EXCEEDED':
        return $localize`:@@share.err.rateLimited:Too many attempts. Please wait a minute and try again.`;
    }
    if (error.status === 0) return $localize`:@@share.err.unreachable:The server is not reachable.`;
  }
  return $localize`:@@share.err.generic:Something went wrong. Please try again.`;
}
