import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { email, form, FormField, required, schema, submit } from '@angular/forms/signals';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ConfirmDialog } from '@app/home/ui/confirm-dialog/confirm-dialog';
import { AuthStore } from '@app/shared/auth/data/auth-store';
import { AccessLevel, hasAccess } from '@app/shared/auth/models/access';
import {
  ResourceAccessClient,
  ResourceAccessOverviewResponse,
  UserAccessEntry,
} from '@app/shared/auth/data/resource-access-client';
import { VaultDetailStore } from '@app/vaults/data/vault-detail-store';
import { VaultGroupMember, VaultMember } from '@app/vaults/models/vault';
import { SecretsPanel } from '@app/secrets/ui/secrets-panel/secrets-panel';
import { AccessRequestsPanel } from '@app/vaults/ui/access-requests-panel/access-requests-panel';
import { toDateInput, todayAsDateInput, untilEndOfDay } from '@app/vaults/util/expiry';

interface MemberFormModel {
  email: string;
  accessLevel: AccessLevel;
}

@Component({
  selector: 'app-vault-detail',
  imports: [DatePipe, RouterLink, FormField, ConfirmDialog, SecretsPanel, AccessRequestsPanel],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './vault-detail.html',
})
export class VaultDetail implements OnInit {
  readonly vaultId = input.required<string>();

  protected readonly store = inject(VaultDetailStore);
  private readonly user = inject(AuthStore).user;
  private readonly accessClient = inject(ResourceAccessClient);

  protected readonly accessOverviewOpen = signal(false);
  protected readonly accessOverview = signal<ResourceAccessOverviewResponse | null>(null);
  protected readonly accessOverviewLoading = signal(false);

  protected readonly isAdmin = computed(() => this.user()?.role === 'ADMINISTRATOR');
  protected readonly hasAccess = hasAccess;
  protected readonly grantableLevels: readonly AccessLevel[] = ['READ', 'WRITE', 'MANAGE'];
  protected readonly removing = signal<VaultMember | null>(null);
  protected readonly removingGroup = signal<VaultGroupMember | null>(null);
  protected readonly newGroupId = signal('');
  protected readonly newGroupLevel = signal<AccessLevel>('READ');
  protected readonly newMemberUntil = signal('');
  protected readonly newGroupUntil = signal('');
  protected readonly today = todayAsDateInput();
  protected readonly toDateInput = toDateInput;
  protected readonly renaming = signal(false);
  protected readonly archiving = signal(false);
  protected readonly deleting = signal(false);
  protected readonly editName = signal('');
  protected readonly editDescription = signal('');

  protected readonly removeHeading = $localize`:@@vaultDetail.removeTitle:Remove member?`;
  protected readonly removeGroupHeading = $localize`:@@vaultDetail.removeGroupTitle:Remove group?`;
  protected readonly removeLabel = $localize`:@@vaultDetail.confirmRemove:Remove`;
  protected readonly cancelLabel = $localize`:@@vaultDetail.cancel:Cancel`;
  protected readonly renameHeading = $localize`:@@vaultDetail.renameTitle:Rename vault?`;
  protected readonly renameLabel = $localize`:@@vaultDetail.confirmRename:Save`;
  protected readonly archiveHeading = $localize`:@@vaultDetail.archiveTitle:Archive vault?`;
  protected readonly archiveLabel = $localize`:@@vaultDetail.confirmArchive:Archive`;
  protected readonly deleteHeading = $localize`:@@vaultDetail.deleteTitle:Delete vault?`;
  protected readonly deleteLabel = $localize`:@@vaultDetail.confirmDelete:Delete`;

  protected readonly newMember = signal<MemberFormModel>({ email: '', accessLevel: 'READ' });
  protected readonly memberForm = form(
    this.newMember,
    schema<MemberFormModel>((path) => {
      required(path.email);
      email(path.email);
    }),
  );

  ngOnInit(): void {
    void this.store.load(this.vaultId(), this.isAdmin()).then(() => this.store.loadGroups());
  }

  protected async openVaultAccessOverview(): Promise<void> {
    this.accessOverviewOpen.set(true);
    this.accessOverviewLoading.set(true);
    try {
      const data = await firstValueFrom(this.accessClient.overview('VAULT', this.vaultId()));
      this.accessOverview.set(data);
    } finally {
      this.accessOverviewLoading.set(false);
    }
  }

  protected async revokeVaultUserDirect(user: UserAccessEntry): Promise<void> {
    await firstValueFrom(this.accessClient.revokeUserAccess('VAULT', this.vaultId(), user.userId, false));
    await Promise.all([this.openVaultAccessOverview(), this.store.reloadMembers()]);
  }

  protected async addMember(): Promise<void> {
    await submit(this.memberForm, async () => {
      const { email, accessLevel } = this.newMember();
      if (await this.store.addMember(email.trim(), accessLevel, untilEndOfDay(this.newMemberUntil()))) {
        this.newMember.set({ email: '', accessLevel: 'READ' });
        this.newMemberUntil.set('');
      }
    });
  }

  protected async changeLevel(member: VaultMember, event: Event): Promise<void> {
    const select = event.target as HTMLSelectElement;
    const level = select.value as AccessLevel;
    if (level === member.accessLevel) return;
    if (!(await this.store.updateMember(member.userId, level, member.expiresAt))) select.value = member.accessLevel;
  }

  protected async changeMemberUntil(member: VaultMember, event: Event): Promise<void> {
    const input = event.target as HTMLInputElement;
    const until = untilEndOfDay(input.value);
    if (!(await this.store.updateMember(member.userId, member.accessLevel, until))) {
      input.value = toDateInput(member.expiresAt);
    }
  }

  protected clearMemberUntil(member: VaultMember): Promise<boolean> {
    return this.store.updateMember(member.userId, member.accessLevel, null);
  }

  protected openRemove(member: VaultMember): void {
    this.store.clearSaveError();
    this.removing.set(member);
  }

  protected async confirmRemove(): Promise<void> {
    const member = this.removing();
    if (member === null) return;
    if (await this.store.removeMember(member.userId)) this.removing.set(null);
  }

  protected async addGroup(): Promise<void> {
    const groupId = this.newGroupId();
    if (groupId === '') return;
    if (await this.store.setGroupLevel(groupId, this.newGroupLevel(), untilEndOfDay(this.newGroupUntil()))) {
      this.newGroupId.set('');
      this.newGroupLevel.set('READ');
      this.newGroupUntil.set('');
    }
  }

  protected async changeGroupLevel(group: VaultGroupMember, event: Event): Promise<void> {
    const select = event.target as HTMLSelectElement;
    const level = select.value as AccessLevel;
    if (level === group.accessLevel) return;
    if (!(await this.store.setGroupLevel(group.groupId, level, group.expiresAt))) select.value = group.accessLevel;
  }

  protected async changeGroupUntil(group: VaultGroupMember, event: Event): Promise<void> {
    const input = event.target as HTMLInputElement;
    const until = untilEndOfDay(input.value);
    if (!(await this.store.setGroupLevel(group.groupId, group.accessLevel, until))) {
      input.value = toDateInput(group.expiresAt);
    }
  }

  protected clearGroupUntil(group: VaultGroupMember): Promise<boolean> {
    return this.store.setGroupLevel(group.groupId, group.accessLevel, null);
  }

  protected openRemoveGroup(group: VaultGroupMember): void {
    this.store.clearSaveError();
    this.removingGroup.set(group);
  }

  protected async confirmRemoveGroup(): Promise<void> {
    const group = this.removingGroup();
    if (group === null) return;
    if (await this.store.removeGroup(group.groupId)) this.removingGroup.set(null);
  }

  protected openRename(): void {
    const vault = this.store.vault();
    if (vault === null) return;
    this.store.clearSaveError();
    this.editName.set(vault.name);
    this.editDescription.set(vault.description ?? '');
    this.renaming.set(true);
  }

  protected async confirmRename(): Promise<void> {
    const name = this.editName().trim();
    if (name === '') return;
    const description = this.editDescription().trim();
    if (await this.store.update(name, description === '' ? null : description)) {
      this.renaming.set(false);
    }
  }

  protected async confirmArchive(): Promise<void> {
    this.store.clearSaveError();
    if (await this.store.archive()) this.archiving.set(false);
  }

  protected async confirmDelete(): Promise<void> {
    this.store.clearSaveError();
    if (await this.store.delete()) {
      this.deleting.set(false);
      window.location.href = '/vaults';
    }
  }
}
