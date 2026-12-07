import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  effect,
  ElementRef,
  inject,
  input,
  OnInit,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { SecureClipboard } from '@app/secrets/data/secure-clipboard';
import { Secret } from '@app/secrets/models/secret';
import { ShareLinksStore } from '@app/share/data/share-links-store';
import { DEFAULT_EXPIRY_MINUTES, expiryOptions, VIEW_OPTIONS } from '@app/share/util/share-link';

/**
 * Modal dialog to share one secret with a one-time link (spec 4.4): choose how long the link opens
 * and how often, create it, copy its address — shown only this once — and revoke existing links.
 * Offered to people with MANAGE on the vault; the backend checks it again.
 */
@Component({
  selector: 'app-share-link-dialog',
  imports: [DatePipe],
  providers: [ShareLinksStore],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './share-link-dialog.html',
})
export class ShareLinkDialog implements OnInit {
  readonly vaultId = input.required<string>();
  readonly secret = input.required<Secret>();

  readonly closed = output<void>();

  protected readonly store = inject(ShareLinksStore);
  protected readonly clipboard = inject(SecureClipboard);
  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');

  protected readonly expiryChoices = expiryOptions();
  protected readonly viewChoices = VIEW_OPTIONS;
  protected readonly expiresInMinutes = signal(DEFAULT_EXPIRY_MINUTES);
  protected readonly maxViews = signal(1);

  constructor() {
    effect(() => {
      const el = this.dialog().nativeElement;
      if (!el.open) el.showModal();
    });
  }

  ngOnInit(): void {
    void this.store.load(this.vaultId(), this.secret().id);
  }

  protected onExpiryChange(event: Event): void {
    this.expiresInMinutes.set(Number((event.target as HTMLSelectElement).value));
  }

  protected onViewsChange(event: Event): void {
    this.maxViews.set(Number((event.target as HTMLSelectElement).value));
  }

  protected create(): void {
    void this.store.create({ expiresInMinutes: this.expiresInMinutes(), maxViews: this.maxViews() });
  }

  protected copy(url: string): void {
    void this.clipboard.copy(url);
  }

  protected revoke(linkId: string): void {
    void this.store.revoke(linkId);
  }
}
