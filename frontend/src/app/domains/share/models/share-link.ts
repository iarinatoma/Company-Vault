import { SecretFields, SecretType } from '@app/secrets/models/secret';

/** How long a new link opens and how often (the backend allows 5 minutes to 7 days, 1 to 10 views). */
export interface ShareLinkInput {
  readonly expiresInMinutes: number;
  readonly maxViews: number;
}

/** A link that was just created; its token is in this response only and can never be shown again. */
export interface CreatedShareLink {
  readonly id: string;
  readonly token: string;
  readonly expiresAt: string;
  readonly maxViews: number;
}

/** An existing link of a secret, as the list shows it — never with its token. */
export interface ShareLink {
  readonly id: string;
  readonly createdAt: string;
  readonly expiresAt: string;
  readonly maxViews: number;
  readonly viewCount: number;
  /** False once the link has expired or all views are used. */
  readonly active: boolean;
}

/** What someone holding the link sees after opening it. */
export interface SharedSecret {
  readonly name: string;
  readonly type: SecretType;
  readonly value: string;
  readonly fields: SecretFields;
  readonly expiresAt: string;
  readonly remainingViews: number;
}
