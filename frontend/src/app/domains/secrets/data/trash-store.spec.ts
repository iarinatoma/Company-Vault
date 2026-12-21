import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideTestBackend } from '@app-testing/test-backend';
import { TrashedSecret } from '@app/secrets/models/trashed-secret';
import { TrashStore } from './trash-store';

const BASE = '/api/v1/vaults/v1/trash';

const OLD_MAIL: TrashedSecret = {
  id: 's1',
  vaultId: 'v1',
  folderId: null,
  name: 'Old mail',
  type: 'LOGIN',
  deletedByEmail: 'manager@example.com',
  deletedAt: '2026-12-15T10:00:00Z',
  purgeAt: '2027-01-14T10:00:00Z',
};
const WIFI: TrashedSecret = { ...OLD_MAIL, id: 's2', name: 'Wi-Fi' };

describe('TrashStore', () => {
  let store: TrashStore;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [TrashStore, ...provideTestBackend()] });
    store = TestBed.inject(TrashStore);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function loadTrash(): Promise<void> {
    const loaded = store.load('v1');
    http.expectOne(BASE).flush([OLD_MAIL, WIFI]);
    await loaded;
  }

  it('loads the deleted secrets of a vault', async () => {
    await loadTrash();

    expect(store.items()).toEqual([OLD_MAIL, WIFI]);
    expect(store.loading()).toBe(false);
    expect(store.loadError()).toBeNull();
  });

  it('restoring takes the secret off the trash list', async () => {
    await loadTrash();

    const restored = store.restore('s1');
    http.expectOne({ method: 'POST', url: `${BASE}/s1/restore` }).flush(null);

    expect(await restored).toBe(true);
    expect(store.items()).toEqual([WIFI]);
  });

  it('deleting for good takes the secret off the trash list', async () => {
    await loadTrash();

    const deleted = store.deleteForGood('s2');
    http.expectOne({ method: 'DELETE', url: `${BASE}/s2` }).flush(null);

    expect(await deleted).toBe(true);
    expect(store.items()).toEqual([OLD_MAIL]);
  });

  it('explains when only vault managers may open the trash', async () => {
    const loaded = store.load('v1');
    http.expectOne(BASE).flush({ code: 'FORBIDDEN' }, { status: 403, statusText: 'Forbidden' });
    await loaded;

    expect(store.loadError()).toBe('Only vault managers can see and change the trash.');
    expect(store.items()).toEqual([]);
  });

  it('keeps the secret in the list when the vault is archived', async () => {
    await loadTrash();

    const restored = store.restore('s1');
    http
      .expectOne(`${BASE}/s1/restore`)
      .flush({ code: 'VAULT_ARCHIVED' }, { status: 409, statusText: 'Conflict' });

    expect(await restored).toBe(false);
    expect(store.saveError()).toBe('This vault is archived: nothing can be restored or deleted.');
    expect(store.items()).toEqual([OLD_MAIL, WIFI]);
  });
});
