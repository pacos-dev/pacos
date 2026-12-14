# Retry-safe initial provisioning (#93, #94, #95)

The final installer step checks Binder validation before provisioning. Group mode
stores both password fields separately and rejects reserved guest login, missing
or mismatched credentials. A provisioning exception is logged server-side;
the wizard displays a generic error, retains its session and re-enables retry.

Registry settings, account creation/roles, default dock and the installed
marker are committed in one core database transaction. Concurrent requests
to the installer service are serialized within the PacOS process. An already
installed system is not provisioned again. Existing accounts are resolved by
the effective login and existing Group credentials must match before ROOT
is assigned. Required dock entries are added only when missing, and plugin
auto-update opt-out is retained.

The guest account is the only reserved user identity (ID 1). The installer
reserves it explicitly in HSQLDB; a failed transaction may consume sequence
values but cannot consume this identity. A conflicting existing identity is
rejected rather than overwritten. New guest credentials are random. The
administrator is an ordinary generated account with the ROOT role; user ID 2
has no authorization significance. Single mode still creates the account
named admin and automatic login requires its ROOT role.

Use UserSession.isAdminSession() for session-based administrative checks.
UserDTO.ADMIN_ID and UserDTO.isAdminSession() have been removed. The ROOT role
does not bypass the separate API permission scope. Credential Vault uses
persisted role membership, including in its bulk-access snapshot.

The real-transaction integration tests inject failures after registry and
user/dock provisioning in both Single and Group modes, then retry. They also
cover pre-existing partial state, credential mismatch and repeated finish.
This concerns provisioning in the core database, not system update rollback
or recovery from damaged storage (#54). Existing guest-identity conflicts
require explicit repair; no user records are deleted or reassigned.
