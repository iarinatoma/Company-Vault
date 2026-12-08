import { AccessLevel } from '@app/shared/auth/models/access';

export type VaultType = 'GENERAL' | 'PERSONAL' | 'PROJECT';

/** Shape of the backend's `VaultResponse`: metadata plus the caller's own access level. */
export interface Vault {
  readonly id: string;
  readonly name: string;
  readonly description: string | null;
  readonly type: VaultType;
  readonly archived: boolean;
  readonly createdAt: string;
  readonly accessLevel: AccessLevel;
  /** True if the caller may open the vault's secrets: READ on the vault, or access to some folder or secret inside. */
  readonly canEnter: boolean;
}

/** A new general vault; the owner gets MANAGE, the creating admin gets no automatic access. */
export interface CreateVaultInput {
  readonly name: string;
  readonly description: string | null;
  readonly ownerId: string;
}


/** A new project vault: a project owner leaves `ownerId` empty (they become the owner); an admin chooses one. */
export interface CreateProjectVaultInput {
  readonly name: string;
  readonly description: string | null;
  readonly ownerId: string | null;
}

/** One row of "who has access to this vault?". */
export interface VaultMember {
  readonly userId: string;
  readonly email: string;
  readonly accessLevel: AccessLevel;
  /** When the access ends (ISO instant); null means it does not end. */
  readonly expiresAt: string | null;
  /** For a temporary upgrade: the level they have again when it ends; null otherwise. */
  readonly thenLevel: AccessLevel | null;
}


/** A group with access to a vault — every member of the group gets at least this level. */
export interface VaultGroupMember {
  readonly groupId: string;
  readonly name: string;
  readonly accessLevel: AccessLevel;
  /** When the group's access ends (ISO instant); null means it does not end. */
  readonly expiresAt: string | null;
  /** For a temporary upgrade: the level the group has again when it ends; null otherwise. */
  readonly thenLevel: AccessLevel | null;
}

/** A group as the "add group" picker shows it. */
export interface GroupOption {
  readonly id: string;
  readonly name: string;
}