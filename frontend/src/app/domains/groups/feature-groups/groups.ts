import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { GroupsStore } from '@app/groups/data/groups-store';
import { Group, GroupInput } from '@app/groups/models/group';
import { GroupForm } from '@app/groups/ui/group-form/group-form';
import { UsersClient } from '@app/home/data/users-client';
import { ConfirmDialog } from '@app/home/ui/confirm-dialog/confirm-dialog';
import { User } from '@app/shared/auth/models/auth';

/**
 * Group management for administrators (spec 4.4/4.7): the groups on the left, the selected
 * group's members on the right. Who gets access through a group is decided on the vault.
 */
@Component({
  selector: 'app-groups',
  imports: [GroupForm, ConfirmDialog],
  providers: [GroupsStore],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './groups.html',
})
export class Groups implements OnInit {
  protected readonly store = inject(GroupsStore);
  private readonly usersClient = inject(UsersClient);

  /** 'new' while creating, the group while renaming, null when the dialog is closed. */
  protected readonly editing = signal<Group | 'new' | null>(null);
  protected readonly editTarget = computed(() => {
    const target = this.editing();
    return target === 'new' ? null : target;
  });
  protected readonly deleting = signal<Group | null>(null);

  protected readonly users = signal<readonly User[]>([]);
  protected readonly userToAdd = signal('');
  /** Users who are not in the selected group yet. */
  protected readonly addableUsers = computed(() => {
    const memberIds = this.store.memberIds();
    return this.users().filter((user) => !memberIds.has(user.id));
  });

  protected readonly deleteHeading = $localize`:@@groups.deleteTitle:Delete group?`;
  protected readonly deleteLabel = $localize`:@@groups.confirmDelete:Delete`;
  protected readonly cancelLabel = $localize`:@@groups.cancel:Cancel`;

  ngOnInit(): void {
    void this.store.load();
    void this.loadUsers();
  }

  protected select(group: Group): void {
    this.userToAdd.set('');
    void this.store.select(group.id);
  }

  protected openCreate(): void {
    this.store.clearSaveError();
    this.editing.set('new');
  }

  protected openRename(group: Group): void {
    this.store.clearSaveError();
    this.editing.set(group);
  }

  protected openDelete(group: Group): void {
    this.store.clearSaveError();
    this.deleting.set(group);
  }

  protected async save(input: GroupInput): Promise<void> {
    const target = this.editing();
    if (target === null) return;
    const ok = target === 'new' ? await this.store.create(input) : await this.store.update(target.id, input);
    if (ok) this.editing.set(null);
  }

  protected async confirmDelete(): Promise<void> {
    const target = this.deleting();
    if (target === null) return;
    if (await this.store.remove(target.id)) this.deleting.set(null);
  }

  protected onUserToAddChange(event: Event): void {
    this.userToAdd.set((event.target as HTMLSelectElement).value);
  }

  protected async addMember(): Promise<void> {
    const userId = this.userToAdd();
    if (userId === '') return;
    if (await this.store.addMember(userId)) this.userToAdd.set('');
  }

  protected removeMember(userId: string): void {
    void this.store.removeMember(userId);
  }

  private async loadUsers(): Promise<void> {
    try {
      const page = await firstValueFrom(this.usersClient.list(0, 500));
      this.users.set(page.content);
    } catch {
      this.users.set([]);
    }
  }
}
