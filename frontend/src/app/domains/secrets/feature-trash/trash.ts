import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, input, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ConfirmDialog } from '@app/home/ui/confirm-dialog/confirm-dialog';
import { TrashStore } from '@app/secrets/data/trash-store';
import { SecretType } from '@app/secrets/models/secret';
import { TrashedSecret } from '@app/secrets/models/trashed-secret';
import { secretTypeLabel } from '@app/secrets/util/secret-fields';

/**
 * The trash of one vault (`/vaults/:vaultId/trash`): deleted secrets with who deleted them, when,
 * and when they will be deleted for good — restore or delete for good. Only vault managers get
 * the list; everyone else sees the backend's refusal.
 */
@Component({
  selector: 'app-trash',
  imports: [DatePipe, RouterLink, ConfirmDialog],
  providers: [TrashStore],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './trash.html',
})
export class Trash implements OnInit {
  readonly vaultId = input.required<string>();

  protected readonly store = inject(TrashStore);
  protected readonly deletingForGood = signal<TrashedSecret | null>(null);

  protected readonly deleteHeading = $localize`:@@trash.deleteTitle:Delete for good?`;
  protected readonly deleteLabel = $localize`:@@trash.confirmDelete:Delete for good`;
  protected readonly cancelLabel = $localize`:@@trash.cancel:Cancel`;

  ngOnInit(): void {
    void this.store.load(this.vaultId());
  }

  protected restore(item: TrashedSecret): void {
    void this.store.restore(item.id);
  }

  protected openDelete(item: TrashedSecret): void {
    this.store.clearSaveError();
    this.deletingForGood.set(item);
  }

  protected async confirmDelete(): Promise<void> {
    const item = this.deletingForGood();
    if (item === null) return;
    if (await this.store.deleteForGood(item.id)) this.deletingForGood.set(null);
  }

  protected typeLabel(type: SecretType): string {
    return secretTypeLabel(type);
  }
}
