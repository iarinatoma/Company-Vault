import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideTestBackend } from '@app-testing/test-backend';
import { SecretVersion } from '@app/secrets/models/secret-version';
import { SecretHistoryStore } from './secret-history-store';
import { REVEAL_TIMEOUT_MS } from './secrets-store';

const BASE = '/api/v1/vaults/v1/secrets/s1/versions';

const V2: SecretVersion = {
  id: 'ver2',
  versionNumber: 2,
  name: 'Mail',
  type: 'LOGIN',
  description: null,
  tags: [],
  expiresAt: null,
  changedByEmail: 'editor@example.com',
  changedAt: '2026-12-14T10:00:00Z',
  replacedAt: '2026-12-15T10:00:00Z',
};
const V1: SecretVersion = { ...V2, id: 'ver1', versionNumber: 1, name: 'Old mail' };

describe('SecretHistoryStore', () => {
  let store: SecretHistoryStore;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [SecretHistoryStore, ...provideTestBackend()] });
    store = TestBed.inject(SecretHistoryStore);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function loadHistory(): Promise<void> {
    const loaded = store.load('v1', 's1');
    http.expectOne(BASE).flush([V2, V1]);
    await loaded;
  }

  it('loads the earlier versions of a secret', async () => {
    await loadHistory();

    expect(store.versions()).toEqual([V2, V1]);
    expect(store.loading()).toBe(false);
    expect(store.error()).toBeNull();
  });

  it('shows an old value and hides it again', async () => {
    await loadHistory();

    const shown = store.reveal('ver1');
    http.expectOne(`${BASE}/ver1/value`).flush({ value: 'old-pass' });
    await shown;
    expect(store.revealed().get('ver1')?.value).toBe('old-pass');

    store.hide('ver1');
    expect(store.revealed().has('ver1')).toBe(false);
  });

  it('masks a shown old value again after the reveal timeout', async () => {
    await loadHistory();
    vi.useFakeTimers();
    try {
      const shown = store.reveal('ver1');
      http.expectOne(`${BASE}/ver1/value`).flush({ value: 'old-pass' });
      await shown;

      vi.advanceTimersByTime(TestBed.inject(REVEAL_TIMEOUT_MS));
      expect(store.revealed().has('ver1')).toBe(false);
    } finally {
      vi.useRealTimers();
    }
  });

  it('restores a version', async () => {
    await loadHistory();

    const restored = store.restore('ver1');
    http.expectOne({ method: 'POST', url: `${BASE}/ver1/restore` }).flush(null);

    expect(await restored).toBe(true);
    expect(store.error()).toBeNull();
  });

  it('explains why nothing can be restored in an archived vault', async () => {
    await loadHistory();

    const restored = store.restore('ver1');
    http
      .expectOne(`${BASE}/ver1/restore`)
      .flush({ code: 'VAULT_ARCHIVED' }, { status: 409, statusText: 'Conflict' });

    expect(await restored).toBe(false);
    expect(store.error()).toBe('This vault is archived: versions can be viewed but not restored.');
  });

  it('says when a version no longer exists', async () => {
    await loadHistory();

    const shown = store.reveal('gone');
    http
      .expectOne(`${BASE}/gone/value`)
      .flush({ code: 'SECRET_VERSION_NOT_FOUND' }, { status: 404, statusText: 'Not Found' });
    await shown;

    expect(store.error()).toBe('This version no longer exists.');
    expect(store.revealed().size).toBe(0);
  });
});
