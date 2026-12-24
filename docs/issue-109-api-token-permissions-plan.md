# Token-scoped API permissions (#109)

API tokens represent external applications independently of user accounts. `PermissionScope` distinguishes UI and API permissions; UI roles and token grants are separate. New and
existing tokens initially have no grants. Administrators manage grants using existing token management permissions.

- Authentication resolves credentials and current grants on every request. Invalid, expired or revoked tokens return 401; insufficient permissions return 403.
- Both legacy and isolated MVC dispatch enforce `RequiresApiPermission` on the selected handler. Unclassified handlers are denied. `PublicApiDocumentation` permits only GET/HEAD at
  the exact plugin OpenAPI path.
- API permission definitions belong to a plugin activation and its artifact namespace. Conflicting definitions are rejected. Uninstall makes persisted grants inactive; unavailable
  grants remain visible and removable.
- Synchronous dispatch holds a runtime lease; asynchronous servlet dispatch is disabled. Token list DTOs and `AccessToken.toString()` do not expose credentials. Unexpected dispatch
  errors return a generic 500 response.
- Database SQL execution uses an explicit arbitrary-SQL permission, not a read-only classification based on SQL prefixes.

Existing token values survive migration, but administrators must assign scopes. Older unannotated REST handlers are denied. Legacy shared-context execution is not a security
sandbox for installed code.

The packaged authorization regression uses `-Dpacos.test.apiSecurity.bundles=/path/to/bundles` with `proxy.jar`, `database.jar` and `automata.jar`.
