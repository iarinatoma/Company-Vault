import { HttpErrorResponse } from '@angular/common/http';
import { describeShareError, expiryOptions, shareLinkUrl, tokenFromFragment, VIEW_OPTIONS } from './share-link';

describe('share link helpers', () => {
  it('puts the token into the fragment, which browsers never send to the server', () => {
    expect(shareLinkUrl('https://vault.example', 'abc-_123')).toBe('https://vault.example/share#abc-_123');
  });

  it('reads the token from the fragment and treats a missing or empty one as no token', () => {
    expect(tokenFromFragment('abc-_123')).toBe('abc-_123');
    expect(tokenFromFragment('  ')).toBeNull();
    expect(tokenFromFragment(null)).toBeNull();
    expect(tokenFromFragment(undefined)).toBeNull();
  });

  it('offers only limits the backend accepts (5 minutes to 7 days, 1 to 10 views)', () => {
    for (const option of expiryOptions()) {
      expect(option.minutes).toBeGreaterThanOrEqual(5);
      expect(option.minutes).toBeLessThanOrEqual(7 * 24 * 60);
    }
    for (const views of VIEW_OPTIONS) {
      expect(views).toBeGreaterThanOrEqual(1);
      expect(views).toBeLessThanOrEqual(10);
    }
  });

  it('turns error codes into messages', () => {
    const notFound = new HttpErrorResponse({ status: 404, error: { code: 'SHARE_LINK_NOT_FOUND' } });
    const offline = new HttpErrorResponse({ status: 0 });

    expect(describeShareError(notFound)).toBe('This link no longer exists.');
    expect(describeShareError(offline)).toBe('The server is not reachable.');
    expect(describeShareError(new Error('boom'))).toBe('Something went wrong. Please try again.');
  });
});
