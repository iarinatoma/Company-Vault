import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { APP_CONFIG } from '@app/shared/config/util/app-config';
import { VaultOverview } from '@app/vaults/models/vault-overview';

/** Thin HTTP layer for `/api/v1/admin/vaults`, the overview of all vaults (administrators only). */
@Injectable({ providedIn: 'root' })
export class VaultOverviewClient {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(APP_CONFIG).baseUrl}/api/v1/admin/vaults`;

  overview(): Observable<VaultOverview[]> {
    return this.http.get<VaultOverview[]>(this.url);
  }

  /** Personal vaults are private and not listed; only their number is known. */
  personalVaultCount(): Observable<{ readonly count: number }> {
    return this.http.get<{ readonly count: number }>(`${this.url}/personal-count`);
  }
}
