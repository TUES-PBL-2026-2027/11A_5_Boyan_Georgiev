/**
 * OffLoad backend root package.
 *
 * <p>The code is organised <b>by feature</b> (workspace, machine, project, run, scheduling,
 * execution) instead of by technical layer, so a new feature is a new package and an existing
 * one can grow without touching the others. Inside a feature package the same layout is used
 * once classes appear:
 * <ul>
 *   <li>{@code domain} – JPA entities, value objects and enums (business rules live here);</li>
 *   <li>{@code repository} – Spring Data JPA repositories;</li>
 *   <li>{@code service} – use cases and transactions;</li>
 *   <li>{@code web} – REST controllers and request/response DTOs with validation.</li>
 * </ul>
 * Dependencies point inwards: web → service → repository/domain. Shared code goes to
 * {@code common}. The database schema is owned by Flyway ({@code db/migration}).
 */
package bg.tues.offload;
