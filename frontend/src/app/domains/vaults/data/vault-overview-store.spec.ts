import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideTestBackend } from '@app-testing/test-backend';
import { VaultOverview } from '@app/vaults/models/vault-overview';
import { VaultOverviewStore } from './vault-overview-store';

const URL = '/api/v1/admin/vaults';
const COUNT_URL = `${URL}/personal-count`;

const WEBSHOP: VaultOverview = {
  id: 'v1',
  name: 'Webshop',
  description: null,
  type: 'PROJECT',
  archived: false,
  ownerEmails: ['owner@example.com'],
  memberCount: 3,
  groupCount: 1,
  secretCount: 5,
  createdByEmail: 'admin@example.com',
  createdAt: '2026-12-01T10:00:00Z',
};
const ARCHIVE: VaultOverview = {
  ...WEBSHOP,
  id: 'v2',
  name: 'Archive 2025',
  type: 'GENERAL',
  archived: true,
  ownerEmails: ['lead@example.com'],
  secretCount: 2,
};

describe('VaultOverviewStore', () => {
  let store: VaultOverviewStore;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [VaultOverviewStore, ...provideTestBackend()] });
    store = TestBed.inject(VaultOverviewStore);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function loadOverview(): Promise<void> {
    const loaded = store.load();
    http.expectOne(URL).flush([ARCHIVE, WEBSHOP]);
    http.expectOne(COUNT_URL).flush({ count: 4 });
    await loaded;
  }

  it('loads every vault with the totals', async () => {
    await loadOverview();

    expect(store.visible()).toEqual([ARCHIVE, WEBSHOP]);
    expect(store.vaultCount()).toBe(2);
    expect(store.archivedCount()).toBe(1);
    expect(store.secretCount()).toBe(7);
    expect(store.personalCount()).toBe(4);
    expect(store.loading()).toBe(false);
  });

  it('searches the name and the owners', async () => {
    await loadOverview();

    store.setSearch('shop');
    expect(store.visible()).toEqual([WEBSHOP]);

    store.setSearch('LEAD@');
    expect(store.visible()).toEqual([ARCHIVE]);
  });

  it('filters by type and can hide archived vaults, while the totals stay', async () => {
    await loadOverview();

    store.setType('PROJECT');
    expect(store.visible()).toEqual([WEBSHOP]);

    store.setType(null);
    store.setShowArchived(false);
    expect(store.visible()).toEqual([WEBSHOP]);
    expect(store.vaultCount()).toBe(2);
  });

  it('explains that only administrators see the overview', async () => {
    const loaded = store.load();
    const count = http.expectOne(COUNT_URL);
    http.expectOne(URL).flush({ code: 'FORBIDDEN' }, { status: 403, statusText: 'Forbidden' });
    await loaded;

    expect(store.loadError()).toBe('Only administrators can see this overview.');
    expect(store.items()).toEqual([]);
    expect(count.cancelled).toBe(true);
  });
});
