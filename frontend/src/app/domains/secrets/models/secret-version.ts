import { SecretType } from '@app/secrets/models/secret';

/**
 * An earlier version of a secret, saved before an edit replaced it — metadata only, never the
 * value. `changedAt` / `changedByEmail`: when and by whom the secret was saved with this content;
 * `replacedAt`: when a later edit replaced it.
 */
export interface SecretVersion {
  readonly id: string;
  readonly versionNumber: number;
  readonly name: string;
  readonly type: SecretType;
  readonly description: string | null;
  readonly tags: readonly string[];
  readonly expiresAt: string | null;
  readonly changedByEmail: string | null;
  readonly changedAt: string;
  readonly replacedAt: string;
}
