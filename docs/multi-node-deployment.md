# Multi-node deployment preparation

This is an initial deployment design, not a validated production topology. It does not establish capacity for 8,000 active users. Run representative load, endurance, and node-failure tests before production use. The services below currently use the same application and database; roles are enforced by the reverse proxy and deployment configuration, not by separate application binaries.

## Roles and routing

- **Web:** start two or three instances with `SPRING_PROFILES_ACTIVE=cluster` and `SCHEDULING_ENABLED=false`. Route browser traffic and authentication to these instances.
- **Background:** start exactly one instance with `SPRING_PROFILES_ACTIVE=cluster` and `SCHEDULING_ENABLED=true`. Do not route public traffic to it. A replacement must only start scheduled work after the previous scheduler is confirmed stopped; automatic failover without coordination is unsafe.
- **Event ingestion:** optionally deploy instances with the cluster profile and scheduling disabled; route `/api/events/cases` to them. This is a synchronous HTTP endpoint, not a durable stream or message broker.
- **Search:** optionally deploy instances with the cluster profile and scheduling disabled; route `/api/cases/search` to them. Search still queries the same PostgreSQL database; these instances are not a separate search engine and do not isolate database load.

Use an authenticated, TLS-enabled reverse proxy. Restrict direct network access to application instances; route only the intended paths to each role. Shared sessions allow a search request to use the web login. Do not add optional roles just to reach a particular node count; measure bottlenecks first.

## Prerequisites

1. Back up and migrate the shared PostgreSQL database with the existing setup scripts, then apply `backend/sql/spring-session-postgresql.sql` once. This creates Spring Session tables and is not idempotent. Use a schema migration process with appropriate database permissions.
2. Configure `DB_URL`, `DB_USER`, and `DB_PASSWORD` identically on all nodes. Set `SESSION_COOKIE_SECURE=true` behind HTTPS. Supply `EVENT_API_KEY` securely to every node serving the event API. Do not put secrets in source control.
3. Provide the same shared attachment directory on all nodes via `ATTACHMENTS_DIRECTORY`. All upload-serving nodes require access to a reliable ClamAV service. Configure shared CSV and export paths on the scheduler node.
4. Size database connection pools across **all** nodes, including background and operational connections. Select pool sizes and node resources using measurement; the defaults are not a capacity recommendation.
5. Provision monitoring for application request latency/errors, database connections and locks, sessions, JVM memory, scanner health, and job backlogs. Expose health checks only within a controlled network.

## Important limitations

- The scheduled CSV import and manual `/api/imports` endpoint are **not coordinated across processes**. Disable manual imports operationally while the scheduler can import, or use one designated import process until distributed locking is implemented. A shared file alone does not provide a lock.
- Scheduled exports and email work are not an exactly-once delivery system. Existing duplicate and missed-run limitations in the README still apply.
- Spring Session JDBC shares sessions through PostgreSQL; it adds database load and is not a substitute for load testing. Every authenticated request also queries the user role.
- Attachment scans and file writes hold a transaction and case lock; monitor connection and lock waits. Export currently loads a day's cases into memory.
- `cluster` sets Hibernate schema validation instead of automatic schema updates. The application may report schema validation differences on an existing database; resolve those through reviewed migrations rather than switching production to automatic updates.
- Search contains substring queries and will require query-plan review and potentially suitable indexes at representative data volume. No streaming technology, separate search index, orchestration manifests, or automatic failover is provided by this change.

The default non-cluster profile retains the existing standalone scheduler and in-memory sessions. The cluster profile defaults scheduling off, making scheduler startup an explicit choice.
