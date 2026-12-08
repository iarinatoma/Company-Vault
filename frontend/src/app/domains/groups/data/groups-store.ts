import { HttpErrorResponse } from '@angular/common/http';
import { computed, inject, Injectable, signal } from '@angular/core';
import { firstValueFrom, Observable } from 'rxjs';
import { Group, GroupInput, GroupMember } from '@app/groups/models/group';
import { GroupsClient } from './groups-client';

type Status = 'idle' | 'loading' | 'saving';

/**
 * State of the admin's group page: all groups, the selected group and its members.
 * The server is the source of truth, so every successful write reloads what it changed.
 */
@Injectable()
export class GroupsStore {
  private readonly client = inject(GroupsClient);

  private readonly _groups = signal<readonly Group[]>([]);
  private readonly _selectedId = signal<string | null>(null);
  private readonly _members = signal<readonly GroupMember[]>([]);
  private readonly _status = signal<Status>('idle');
  private readonly _loadError = signal<string | null>(null);
  private readonly _saveError = signal<string | null>(null);

  readonly groups = this._groups.asReadonly();
  readonly selectedId = this._selectedId.asReadonly();
  readonly members = this._members.asReadonly();
  readonly loadError = this._loadError.asReadonly();
  readonly saveError = this._saveError.asReadonly();
  readonly loading = computed(() => this._status() === 'loading');
  readonly saving = computed(() => this._status() === 'saving');
  readonly selected = computed(() => this._groups().find((group) => group.id === this._selectedId()) ?? null);
  /** User ids already in the selected group, so the "add member" list can leave them out. */
  readonly memberIds = computed(() => new Set(this._members().map((member) => member.userId)));

  async load(): Promise<void> {
    this._status.set('loading');
    this._loadError.set(null);
    try {
      this._groups.set(await firstValueFrom(this.client.list()));
      if (this._selectedId() !== null && this.selected() === null) {
        this._selectedId.set(null);
        this._members.set([]);
      }
    } catch (error) {
      this._loadError.set(describe(error));
    } finally {
      this._status.set('idle');
    }
  }

  /** Selects a group and loads its members; null clears the selection. */
  async select(groupId: string | null): Promise<void> {
    this._selectedId.set(groupId);
    this._members.set([]);
    this._saveError.set(null);
    if (groupId === null) return;
    try {
      this._members.set(await firstValueFrom(this.client.members(groupId)));
    } catch (error) {
      this._loadError.set(describe(error));
    }
  }

  /** Each write resolves to `true` on success so the caller can close its dialog. */
  async create(input: GroupInput): Promise<boolean> {
    this._status.set('saving');
    this._saveError.set(null);
    let created: Group;
    try {
      created = await firstValueFrom(this.client.create(input));
    } catch (error) {
      this._saveError.set(describe(error));
      return false;
    } finally {
      this._status.set('idle');
    }
    await this.load();
    await this.select(created.id);
    return true;
  }

  async update(groupId: string, input: GroupInput): Promise<boolean> {
    if (!(await this.write(() => this.client.update(groupId, input)))) return false;
    await this.load();
    return true;
  }

  async remove(groupId: string): Promise<boolean> {
    if (!(await this.write(() => this.client.delete(groupId)))) return false;
    if (this._selectedId() === groupId) await this.select(null);
    await this.load();
    return true;
  }

  async addMember(userId: string): Promise<boolean> {
    const groupId = this._selectedId();
    if (groupId === null) return false;
    if (!(await this.write(() => this.client.addMember(groupId, userId)))) return false;
    await this.reload(groupId);
    return true;
  }

  async removeMember(userId: string): Promise<boolean> {
    const groupId = this._selectedId();
    if (groupId === null) return false;
    if (!(await this.write(() => this.client.removeMember(groupId, userId)))) return false;
    await this.reload(groupId);
    return true;
  }

  clearSaveError(): void {
    this._saveError.set(null);
  }

  /** Reloads the list (member counts) and, if still selected, the group's members. */
  private async reload(groupId: string): Promise<void> {
    await this.load();
    if (this._selectedId() !== groupId) return;
    try {
      this._members.set(await firstValueFrom(this.client.members(groupId)));
    } catch (error) {
      this._loadError.set(describe(error));
    }
  }

  /** Runs one write; false (with an error message) if the server refused. */
  private async write(action: () => Observable<unknown>): Promise<boolean> {
    this._status.set('saving');
    this._saveError.set(null);
    try {
      await firstValueFrom(action());
      return true;
    } catch (error) {
      this._saveError.set(describe(error));
      return false;
    } finally {
      this._status.set('idle');
    }
  }
}

function describe(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    const code = (error.error as { code?: string } | null)?.code;
    switch (code) {
      case 'GROUP_NOT_FOUND':
        return $localize`:@@groups.err.notFound:This group no longer exists.`;
      case 'GROUP_NAME_ALREADY_EXISTS':
        return $localize`:@@groups.err.duplicate:A group with this name already exists.`;
      case 'GROUP_MEMBER_ALREADY_EXISTS':
        return $localize`:@@groups.err.alreadyMember:This user is already in the group.`;
      case 'USER_NOT_FOUND':
        return $localize`:@@groups.err.userNotFound:This user no longer exists.`;
      case 'VALIDATION_FAILED':
        return $localize`:@@groups.err.validation:Please check your input.`;
      case 'FORBIDDEN':
        return $localize`:@@groups.err.forbidden:You are not allowed to do this.`;
    }
    if (error.status === 0) return $localize`:@@groups.err.unreachable:The server is not reachable.`;
  }
  return $localize`:@@groups.err.generic:Something went wrong. Please try again.`;
}
