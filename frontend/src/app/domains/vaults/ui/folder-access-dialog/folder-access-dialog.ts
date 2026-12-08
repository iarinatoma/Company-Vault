import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, input, OnInit, output, signal } from '@angular/core';
import { firstValueFrom, Observable } from 'rxjs';
import { AccessLevel } from '@app/shared/auth/models/access';
import { FolderAccessClient } from '@app/vaults/data/folder-access-client';
import { GroupOption, VaultGroupMember, VaultMember } from '@app/vaults/models/vault';
import { toDateInput, todayAsDateInput, untilEndOfDay } from '@app/vaults/util/expiry';

/**
 * Who has their own access on one folder (spec 4.4): users and groups whose level here overrides
 * what they inherit from the vault — higher or lower; NO_ACCESS hides the folder from them.
 * Removing an entry lets them fall back to what the vault gives them.
 */
@Component({
  selector: 'app-folder-access-dialog',
  imports: [DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './folder-access-dialog.html',
})
export class FolderAccessDialog implements OnInit {
  readonly vaultId = input.required<string>();
  readonly folderId = input.required<string>();
  readonly folderName = input.required<string>();
  readonly closed = output<void>();

  private readonly client = inject(FolderAccessClient);

  protected readonly levels: readonly AccessLevel[] = ['NO_ACCESS', 'READ', 'WRITE', 'MANAGE'];
  protected readonly users = signal<readonly VaultMember[]>([]);
  protected readonly groups = signal<readonly VaultGroupMember[]>([]);
  private readonly groupOptions = signal<readonly GroupOption[]>([]);
  protected readonly addableGroups = computed(() => {
    const taken = new Set(this.groups().map((group) => group.groupId));
    return this.groupOptions().filter((option) => !taken.has(option.id));
  });
  protected readonly loading = signal(true);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly newEmail = signal('');
  protected readonly newUserLevel = signal<AccessLevel>('READ');
  protected readonly newGroupId = signal('');
  protected readonly newGroupLevel = signal<AccessLevel>('READ');
  /** Optional last day of access ("YYYY-MM-DD"), spec 4.4: time-limited access. */
  protected readonly newUserUntil = signal('');
  protected readonly newGroupUntil = signal('');
  protected readonly today = todayAsDateInput();
  protected readonly toDateInput = toDateInput;

  async ngOnInit(): Promise<void> {
    try {
      await this.reload();
      this.groupOptions.set(await firstValueFrom(this.client.groupOptions(this.vaultId(), this.folderId())));
    } catch (error) {
      this.error.set(describe(error));
    } finally {
      this.loading.set(false);
    }
  }

  protected async addUser(): Promise<void> {
    const email = this.newEmail().trim();
    if (email === '') return;
    const until = untilEndOfDay(this.newUserUntil());
    const ok = await this.run(() =>
      this.client.addUser(this.vaultId(), this.folderId(), email, this.newUserLevel(), until),
    );
    if (ok) {
      this.newEmail.set('');
      this.newUserLevel.set('READ');
      this.newUserUntil.set('');
    }
  }

  protected async changeUserLevel(member: VaultMember, event: Event): Promise<void> {
    const select = event.target as HTMLSelectElement;
    const level = select.value as AccessLevel;
    if (level === member.accessLevel) return;
    // Keeps the user's time limit.
    const ok = await this.run(() =>
      this.client.updateUser(this.vaultId(), this.folderId(), member.userId, level, member.expiresAt),
    );
    if (!ok) select.value = member.accessLevel;
  }

  /** A new last day for a user (keeps the level); an empty date removes the time limit. */
  protected async changeUserUntil(member: VaultMember, event: Event): Promise<void> {
    const input = event.target as HTMLInputElement;
    const until = untilEndOfDay(input.value);
    const ok = await this.run(() =>
      this.client.updateUser(this.vaultId(), this.folderId(), member.userId, member.accessLevel, until),
    );
    if (!ok) input.value = toDateInput(member.expiresAt);
  }

  protected clearUserUntil(member: VaultMember): Promise<boolean> {
    return this.run(() =>
      this.client.updateUser(this.vaultId(), this.folderId(), member.userId, member.accessLevel, null),
    );
  }

  protected removeUser(member: VaultMember): Promise<boolean> {
    return this.run(() => this.client.removeUser(this.vaultId(), this.folderId(), member.userId));
  }

  protected async addGroup(): Promise<void> {
    const groupId = this.newGroupId();
    if (groupId === '') return;
    const until = untilEndOfDay(this.newGroupUntil());
    const ok = await this.run(() =>
      this.client.setGroupLevel(this.vaultId(), this.folderId(), groupId, this.newGroupLevel(), until),
    );
    if (ok) {
      this.newGroupId.set('');
      this.newGroupLevel.set('READ');
      this.newGroupUntil.set('');
    }
  }

  protected async changeGroupLevel(group: VaultGroupMember, event: Event): Promise<void> {
    const select = event.target as HTMLSelectElement;
    const level = select.value as AccessLevel;
    if (level === group.accessLevel) return;
    // Keeps the group's time limit.
    const ok = await this.run(() =>
      this.client.setGroupLevel(this.vaultId(), this.folderId(), group.groupId, level, group.expiresAt),
    );
    if (!ok) select.value = group.accessLevel;
  }

  /** A new last day for a group (keeps the level); an empty date removes the time limit. */
  protected async changeGroupUntil(group: VaultGroupMember, event: Event): Promise<void> {
    const input = event.target as HTMLInputElement;
    const until = untilEndOfDay(input.value);
    const ok = await this.run(() =>
      this.client.setGroupLevel(this.vaultId(), this.folderId(), group.groupId, group.accessLevel, until),
    );
    if (!ok) input.value = toDateInput(group.expiresAt);
  }

  protected clearGroupUntil(group: VaultGroupMember): Promise<boolean> {
    return this.run(() =>
      this.client.setGroupLevel(this.vaultId(), this.folderId(), group.groupId, group.accessLevel, null),
    );
  }

  protected removeGroup(group: VaultGroupMember): Promise<boolean> {
    return this.run(() => this.client.removeGroup(this.vaultId(), this.folderId(), group.groupId));
  }

  /** Runs one change, then reloads users and groups from the server (the source of truth). */
  private async run(action: () => Observable<unknown>): Promise<boolean> {
    this.saving.set(true);
    this.error.set(null);
    try {
      await firstValueFrom(action());
      await this.reload();
      return true;
    } catch (error) {
      this.error.set(describe(error));
      return false;
    } finally {
      this.saving.set(false);
    }
  }

  private async reload(): Promise<void> {
    const [users, groups] = await Promise.all([
      firstValueFrom(this.client.users(this.vaultId(), this.folderId())),
      firstValueFrom(this.client.groups(this.vaultId(), this.folderId())),
    ]);
    this.users.set(users);
    this.groups.set(groups);
  }
}

function describe(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    const code = (error.error as { code?: string } | null)?.code;
    switch (code) {
      case 'USER_NOT_FOUND':
        return $localize`:@@folderAccess.err.userNotFound:There is no user with this e-mail address.`;
      case 'GROUP_NOT_FOUND':
        return $localize`:@@folderAccess.err.groupNotFound:This group does not exist any more.`;
      case 'VALIDATION_FAILED':
        return $localize`:@@folderAccess.err.validation:Please check your input. Auditors cannot be given access.`;
      case 'VAULT_ARCHIVED':
        return $localize`:@@folderAccess.err.archived:This vault is archived and read-only.`;
      case 'FOLDER_NOT_FOUND':
        return $localize`:@@folderAccess.err.folderNotFound:This folder does not exist any more.`;
      case 'FORBIDDEN':
        return $localize`:@@folderAccess.err.forbidden:You need MANAGE on this folder to change who has access.`;
    }
    if (error.status === 0) return $localize`:@@folderAccess.err.unreachable:The server is not reachable.`;
  }
  return $localize`:@@folderAccess.err.generic:Something went wrong. Please try again.`;
}