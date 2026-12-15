# Issue 109 — token-scoped API permissions

Source: https://github.com/pacos-dev/pacos/issues/109 (open, no comments at review).
Date: 2026-12-14. Platform baseline RELEASE_3.8 at d2fc8bcc.
Plugin source baselines: Database 8a872e7, Proxy 6444359, Automata 222419a;
ApiNity 61092785, Explorer 6191170, Glogg 3bb68ba, MockServer 7fdb057.
This document records the initial audit and the revised architecture approved
on 2026-12-14. The initial implementation is tracked below.

## Existing behavior and findings

| Severity | Component | Finding |
|---|---|---|
| P0 | PluginRequestFilter, ApiTokenService, ApiTokenRepository | The filter validates active status and expiration but does not authorize an operation. There is no token scope model or API principal. |
| P0 | Database QueryApi, FullAccessApiQueryPolicy, QueryService | Both REST SQL methods use the same policy and execution service. The policy only checks a non-null query. Execution selection and the configured read-only flag rely on SQL classification; JDBC grants remain the actual database security boundary. Do not equate the select endpoint with read-only capability. |
| P0 | InternalApiAccessImpl | The legacy API accepts a caller-supplied plugin-prefixed token name and can return an existing secret or create a never-expiring token. There is no owner binding. This service is not on the isolated runtime export list; it must not be added as-is. No current consumer was found in the seven reviewed plugin production trees. Legacy context visibility remains a separate boundary. |
| P1 | PluginRequestFilter, SwaggerUIConfigReload | Public documentation is recognized by a path suffix in the authentication filter, independently of exact mapped method and documented operation. Replace with explicit exact documentation mapping and allowed method policy. |
| P1 | RequestMapping, IsolatedSpringRuntime | Legacy dispatch invokes the MVC handler adapter directly, whereas isolated dispatch uses its own DispatcherServlet. An authorization mechanism relying only on one runtime's Spring interceptor cannot cover both. |
| P1 | ApiToken, ApiTokenDTOMapper, AccessToken | Tokens are stored as plaintext and included in token list DTOs even though the grid shows a mask. Record string representations may contain secret values. Generation uses 32 bytes from SecureRandom, which should be retained. |
| P1 | ApiTokenFormLayout, ApiTokenGridView, ApiTokenService | UI controls check management permissions when enabled, but mutations do not explicitly enforce those permissions in a dedicated server-side management service. Separate interactive administration from machine authentication and internal credentials. |
| P1 | PluginRequestFilter | Unexpected exceptions are logged and their messages forwarded to HTTP clients. Return generic error responses and safe correlation identifiers instead. Audit log content; do not log raw credentials or SQL. |

No core REST controllers were found in the reviewed core production source.
The current filter still needs a design that supports future core endpoints.
Current token validation queries persistence per request, so there is no
authorization cache to invalidate. Revoked, removed and expired tokens fail
validation. Expiration uses LocalDate and the existing exclusive date boundary.
Keep that behavior explicit in documentation and tests.

## Endpoint inventory and proposed stable permissions

| Owner | Operation | Proposed permission |
|---|---|---|
| Database | List configured connections | database.api.connection.read |
| Database | SQL execution with modifying capability | database.api.query.execute |
| Proxy | List/get server definitions and runtime state | proxy.api.server.read |
| Proxy | Start/stop listener | proxy.api.server.control |
| Proxy | Change committed destination | proxy.api.server.destination.update |
| Automata | Health endpoint | automata.api.health.read |
| Core | Future protected operations | system.api.<operation> |

Names are proposals, not implemented identifiers. Database resource-level restrictions and read-only execution are future extensions.
The initial execution grant authorizes SQL using the configured JDBC credentials;
its broad effect must be explained in the token modal. Do not expose a database.query.read
permission until the policy actually enforces read-only behavior. Arbitrary SQL,
procedures, DDL, side effects in functions, multi-statement input and dialect
differences cannot be secured by parsing prefixes or HTTP verbs. Require
database-side least-privilege principals and explicit eligible connection
configuration; an application read-only flag or Connection.setReadOnly alone
is not sufficient. Treat modifying SQL as arbitrary execution under the JDBC
principal; do not claim independent DML/DDL guarantees without enforcement.

ApiNity, Explorer, Glogg and MockServer have no mapped PacOS REST controller
in the reviewed production sources. Independently served mock/proxy traffic
is a different service boundary and is not authorized by PacOS API tokens.

## Approved architecture — 2026-12-14

- Tokens represent external applications independently of users. Do not assign
  roles or bind authorization to a human owner. Preserve existing token creation,
  expiration, revocation and deletion. Administrative audit metadata is not
  the token principal.
- Extend the existing Permission SPI with PermissionScope (UI, API), default UI
  for source and binary compatibility. Dedicated API permission enums declare
  API scope. Keep one persistent catalog and existing plugin enum discovery.
  The scope is part of a stable key's identity; reject conflicting redefinitions.
- User roles, including root's effective permissions, contain UI permissions
  only. Token grants contain API permissions only. Enforce separation at the
  server-side assignment boundary as well as in the UI.
- Store token-to-permission assignments directly, not token roles. New and
  existing tokens initially have no grants. Keep the generation form unchanged.
  Add a shield action to the token grid opening an API-only permission modal
  grouped by existing categories. Edit grants independently of token value.
  Reuse existing token generation/management authority; do not introduce new
  administrative permission keys. Viewing settings alone must not grant edit
  rights. The user authorized to generate tokens can edit their grants.
- Separate a core API authorization facade from persistence and UI. Resolve
  active credentials and explicit grants; no positive authorization cache.
  HTTP 401 for invalid, expired or revoked credentials, 403 for insufficient
  permissions. After commit, grant changes affect subsequent requests.
- Declare endpoint requirements explicitly through the shared base contract.
  Enforce the actual selected MVC handler in both runtime modes while holding
  the activation lease. Do not retain handler classes or plugin Spring objects
  in core. Unknown or unclassified operations deny by default once enforcement
  is enabled. Public documentation must be an exact explicit GET/HEAD exception.
- Discover only owned plugin API declarations and validate namespaces and
  collisions. Persisted grants are inert when their defining operation is
  absent. Preserve existing UI permission lifecycle. No cross-request
  ThreadLocal principal retained on host worker threads.
- Database read access requires actual database-side least privilege; do not
  introduce a misleading read permission based on SQL prefixes. Initially
  offer explicit arbitrary SQL execution plus connection listing, and leave
  read-only/resource-level policy to a separately verified extension.

## Migration and delivery

Existing permission rows default to UI. Existing token rows, values, statuses
and expiry dates remain intact; no implicit grant or wildcard is inserted.
Before activating authorization, provide the token permission modal and migrate
the known endpoint providers. Once active, existing valid tokens without grants
receive 403. This is an intentional compatibility change, not a silent fallback.

1. Scope foundation: extend Permission, preserve scalar scope during discovery,
   persist scope, isolate role/user permissions, create the token grant relation
   and validated grant service with existing administrative authority.
2. Token UI: add a modal accessible from the token grid; API-only catalog,
   explicit save, refresh, empty grants, unchanged generation form.
3. Authorization facade and handler requirement contract; exact documentation
   exception, no raw secret in responses/logs, both HTTP runtime modes tested.
4. Migrate Proxy, Automata health and Database (list + arbitrary SQL execution).
   Verify actual packaged runtime with explicit grants and deny cases.
5. Enable fail-closed enforcement, verify migration and full regression.
   Safe credential hashing/rotation and owner-bound internal issuance remain
   separate follow-up work; do not export legacy InternalApiAccess as-is.

Each slice starts from local RELEASE_3.8 and is reviewed before local squash.
No remote branch, issue mutation, snapshot publication or deployment is required.
Until the enforcement slice is complete, the existing HTTP authentication
behavior is unchanged and scoped authorization must not be claimed operational.

## Regression and release gates

- Actual Flyway upgrade from existing token rows, active/expired/revoked;
  no implicit grants and no resurrection. New empty grant set denies all
  protected operations after enforcement is enabled. Duplicate names/IDs and
  concurrent revoke/update.
- 401/403/allowed cases in legacy and private runtime, wrong-plugin scope,
  unknown/unclassified handler, method alias, exact docs,
  normal 404 and stop/uninstall/reinstall. No permission leaks into
  replacement activations or other plugins.
- Unauthorized management attempts fail server-side, including stale UI
  permissions; allowed administrators can create/edit/review/revoke.
  Raw credentials absent from DTOs, logs, audit records and error payloads.
- Database arbitrary execution permission tests, with actual read-only DB
  credentials only if a read scope is introduced;
  permission denial before acquiring a session; verify no side effects
  and release of sessions on all failures.
- Existing regression baseline observed on d2fc8bcc: 59 tests selected,
  57 passed, 2 opt-in isolated-factory experiments skipped, no failures or
  errors, BUILD SUCCESS (15.260 s). Includes TokenServiceIntegrationTest,
  InternalApiAccessImplTest, token DTO/view tests, PluginRequestFilterTest,
  filter configuration/wrapper and actual Proxy HTTP isolation experiment.
  Log /tmp/pacos-issue109-baseline.log. This does not establish that new
  authorization acceptance criteria are satisfied.

## Implementation status — slice 1 completed

- Added PermissionScope.UI/API with a default UI method on Permission and
  preserved the scope in scalar PermissionDefinition copies.
- Added Flyway migration V1_2026_12_14_10_53: existing permission rows retain
  UI scope; token-permission join table initially empty. Role configuration,
  role cloning, root/user permission resolution and UserSession checks are
  restricted to UI scope. Conflicting scope changes for an existing key reject.
- Added ApiTokenPermissionService for explicit grant replacement and API-only
  configuration snapshots. It reuses GENERATE_TOKEN authority, rejects missing,
  UI or unknown permissions and inactive/expired tokens, locks the token row
  during replacement, and preserves token value. No new administrative key,
  role assignment or user ownership. Deleting tokens removes assignments.
- Test core context now uses Flyway before Hibernate and does not recreate
  the schema. Existing dock, variable and plugin test fixtures now satisfy
  actual foreign-key and NOT NULL constraints; no production schema constraints
  weakened. Explicitly isolated missing-session and unauthorized-session tests.
- Full Maven reactor regression: 3188 selected, 3161 passed, 27 skipped,
  zero failures/errors, BUILD SUCCESS (38.833 s). Includes an actual Flyway
  upgrade test with existing active/revoked/expired tokens and a UI role grant,
  token grant persistence and removal, scope filtering and denial.
  Log: /tmp/pacos-109-foundation-full2.log.

At this intermediate checkpoint, HTTP authorization had not yet changed.
The subsequent slices below complete the modal, active catalog and enforcement.

## Implementation status — slice 2 completed

- Token grid exposes Manage permissions with a PacOS theme shield icon, using
  the existing GENERATE_TOKEN permission. Revoked and expired tokens cannot
  open the editor. The generation form and credential remain unchanged.
- The managed child modal displays API-only catalog entries grouped by category,
  descriptions, a search field and selection count. Changes are buffered and
  committed only on Save; Cancel, header close and Escape share a discard check.
  Closing the window releases its shortcut registration.
- The editor carries an immutable snapshot of token creation time and assigned
  permission IDs, not the credential. Under the existing token row lock, saving
  rejects changed grants, deleted/recreated tokens and inactive tokens.
- At this checkpoint the API catalog used persisted definitions; active
  ownership and endpoint authorization were added in the final slice below.
- Full Maven reactor regression: 3200 selected, 3173 passed, 27 skipped,
  zero failures/errors, BUILD SUCCESS. Log /tmp/pacos-109-ui-full.log.
  Includes modal filtering, save/empty grants, rejection, discard request,
  managed-window integration and stale editor tests. No browser run.


## Implementation status — final authorization and regression completed

- Active API permission definitions are registered per plugin activation and
  checked against the exact artifact namespace. Conflicting definitions reject;
  removal makes grants inactive without deleting persisted assignments.
  Unavailable assigned permissions remain visible and removable, but cannot be
  newly granted. Authentication resolves the token and its current grants on
  every request, without a shared credential cache.
- Both legacy and isolated MVC dispatch enforce RequiresApiPermission on the
  actual selected handler. Unclassified handlers deny access by default.
  PublicApiDocumentation is accepted only at the exact plugin OpenAPI path for
  GET/HEAD. Requests cannot fall through to an unguarded dispatcher. Async
  dispatch is disabled at the request wrapper; the existing runtime lease
  protects synchronous calls during shutdown.
- Token administration enforces the existing generate/revoke/remove permissions
  at the managed service boundary. API token list DTOs and AccessToken.toString
  no longer disclose raw credentials. Unexpected dispatch errors return a
  generic 500 response.
- Migrated Database (e203c26), Proxy (dea49d3), and Automata (5ef1ed1) on local
  feature/api-token-permissions-3.8 branches, each using the local
  3.8.0-SNAPSHOT plugin API. Endpoint permissions and OpenAPI contracts are
  documented in each repository. Database intentionally uses one arbitrary SQL
  execution permission for both query routes, not a purported read-only scope.
- Full platform reactor: 3215 selected, 3189 passed, 26 optional tests skipped,
  zero failures/errors, BUILD SUCCESS. Database 749/749, Proxy 457/457,
  Automata 609/609; all plugin builds successful.
- Actual packaged MVC regression uses real HSQLDB token persistence and the
  migrated archives, not mocked controller authorization. Covers both runtime
  modes, 401/403/allowed, wrong-plugin grants, revoked/expired tokens, changed
  grants, alias/parameter-sensitive handler selection, unclassified handlers,
  public documentation exceptions, rejected mutations, stop and replacement.
  The final focused run against rebuilt plugin archives includes factory and
  lifecycle/GC checks: 64/64, no skips, BUILD SUCCESS. Collection checks use
  diagnostic SoftRefLRUPolicyMSPerMB=0 only.
- Evidence: /tmp/pacos-109-security-full2.log,
  /tmp/pacos-109-security-final.log, and
  /tmp/pacos-109-{database,plugin-proxy,automata}-final.log.
  The bundled regression is enabled using
  -Dpacos.test.apiSecurity.bundles=/path/to/bundles containing proxy.jar,
  database.jar and automata.jar.
- Deployment compatibility: existing token values are preserved but initially
  have no grants. Administrators must assign scopes. Older unannotated REST
  handlers are denied until migrated; publish the compatible platform API and
  plugin versions together before release.

Remaining separate hardening: hashed credential storage, rotation and
owner-bound legacy InternalApiAccess issuance. The legacy shared-context
runtime is not a sandbox against malicious installed code. No new browser
matrix or live network/penetration test was performed; HTTP checks use actual
MVC dispatch with servlet test requests. No push, snapshot publication or
deployment was performed.
