# Sicherheit: HTTP-Header, XSS- und CSRF-Schutz

## 1. HTTP-Security-Header

| Header | Wert | Ort | Zweck |
| :--- | :--- | :--- | :--- |
| `Strict-Transport-Security` | `max-age=31536000; includeSubDomains` | Backend & Reverse-Proxy | Erzwingt HTTPS für 1 Jahr inkl. Subdomains |
| `Content-Security-Policy` (API Prod) | `default-src 'none'; frame-ancestors 'none'` | Backend (`SecurityConfig`) | Blockiert fremde Ressourcen und Framing für die JSON-API |
| `Content-Security-Policy` (API Dev/Test) | `default-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; frame-ancestors 'none'` | Backend (`SecurityConfig`) | Ermöglicht Swagger UI in Dev/Test |
| `Content-Security-Policy` (Frontend) | `default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'self'; form-action 'self';` | Reverse-Proxy (`nginx/default.conf`) | Schützt die Angular-App vor XSS und Clickjacking |
| `X-Content-Type-Options` | `nosniff` | Reverse-Proxy (`nginx/default.conf`) | Verhindert MIME-Type-Sniffing |
| `X-Frame-Options` | `DENY` | Reverse-Proxy (`nginx/default.conf`) | Zusätzlicher Clickjacking-Schutz |
| `Referrer-Policy` | `strict-origin-when-cross-origin` | Reverse-Proxy (`nginx/default.conf`) | Begrenzt Referer-Informationen bei Cross-Origin-Requests |
| `Permissions-Policy` | `geolocation=(), microphone=(), camera=()` | Reverse-Proxy (`nginx/default.conf`) | Deaktiviert ungenutzte Browser-APIs |

## 2. Prüfung XSS-Schutz (Cross-Site Scripting)

* **Frontend (Angular):** Angular escaped dynamische Inhalte in Templates standardmäßig automatisch.
* **Statische Code-Prüfung:** Eine Suche nach unsicheren DOM-/Script-APIs (`innerHTML`, `outerHTML`, `bypassSecurityTrust`, `document.write`, `eval(`) in `frontend/src/` ergab **keine Treffer**.
* **Backend (Spring Boot):** Die API liefert JSON aus und setzt in Produktion eine strikte CSP (`default-src 'none'; frame-ancestors 'none'`).

## 3. Prüfung CSRF-Schutz (Cross-Site Request Forgery)

* **Stateless Bearer-API:** Spring Security CSRF ist in `SecurityConfig.java` bewusst deaktiviert (`AbstractHttpConfigurer::disable`), da die API stateless mit Bearer-JWT im `Authorization`-Header arbeitet.
* **Cookie-Endpunkte geschützt:** Die einzigen Endpunkte, die sich allein per Cookie authentifizieren (`POST /api/v*/auth/refresh` und `POST /api/v*/auth/logout`), werden durch den `AuthOriginValidationFilter` geschützt. Dieser prüft den `Origin`-Header (bzw. `Referer` als Fallback) gegen die CORS-Allowlist (`properties.cors().allowedOrigins()`) und weist abweichende Origins mit `ORIGIN_NOT_ALLOWED` ab.
* **CORS:** Explizite Origin-Allowlist mit `allowCredentials = true` (keine Wildcards `*`). Erlaubte Header: `Authorization`, `Content-Type`.

## 4. Verifizierung

Die gesetzten HTTP-Header können nach dem Deployment mit folgendem Befehl geprüft werden:

```bash
curl -I https://<frontend-domain>/
curl -I https://<api-domain>/actuator/health