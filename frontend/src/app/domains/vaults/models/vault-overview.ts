import { VaultType } from '@app/vaults/models/vault';

/**
 * One row of the administrators' overview of all vaults — metadata only, never a secret value.
 * `memberCount`: users who reach the vault directly or through a group (auditors never count);
 * `secretCount`: live secrets, the trash not included.
 */
export interface VaultOverview {
  readonly id: string;
  readonly name: string;
  readonly description: string | null;
  readonly type: VaultType;
  readonly archived: boolean;
  /** E-mails of the users with MANAGE on the vault. */
  readonly ownerEmails: readonly string[];
  readonly memberCount: number;
  readonly groupCount: number;
  readonly secretCount: number;
  readonly createdByEmail: string | null;
  readonly createdAt: string;
}
