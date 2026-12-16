import { SecretType } from '@app/secrets/models/secret';

/** A secret in the trash of a vault — metadata only, never its value. */
export interface TrashedSecret {
  readonly id: string;
  readonly vaultId: string;
  readonly folderId: string | null;
  readonly name: string;
  readonly type: SecretType;
  readonly deletedByEmail: string | null;
  readonly deletedAt: string;
  /** When it will be deleted for good unless someone restores it first. */
  readonly purgeAt: string;
}
