import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { firstValueFrom } from 'rxjs';
import { provideTestBackend } from '@app-testing/test-backend';
import { VaultOverviewClient } from './vault-overview-client';

describe('VaultOverviewClient', () => {
  let client: VaultOverviewClient;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: provideTestBackend() });
    client = TestBed.inject(VaultOverviewClient);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('loads the overview of all vaults', async () => {
    const loaded = firstValueFrom(client.overview());
    const get = http.expectOne('/api/v1/admin/vaults');
    expect(get.request.method).toBe('GET');
    get.flush([]);
    expect(await loaded).toEqual([]);
  });

  it('loads the number of personal vaults', async () => {
    const loaded = firstValueFrom(client.personalVaultCount());
    http.expectOne('/api/v1/admin/vaults/personal-count').flush({ count: 3 });
    expect(await loaded).toEqual({ count: 3 });
  });
});
