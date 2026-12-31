package org.avni.server.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import org.avni.server.domain.User;
import org.avni.server.web.request.UserListContract;
import org.joda.time.DateTime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.sql.Timestamp;
import java.util.*;

@Service
public class UserListQueryService {

    private static final String STATUS_EXPR =
            "CASE WHEN u.is_voided THEN 'Deleted' WHEN u.disabled_in_cognito THEN 'Disabled' ELSE 'Active' END";

    private static final String DATABASE_EXPR =
            "CASE WHEN ls.telemetry_id IS NULL THEN NULL WHEN LOWER(ls.active_backend) = 'sqlite' THEN 'SQLite' ELSE 'old' END";

    private static final Map<String, String> SORT_COLUMNS = Map.ofEntries(
            Map.entry("id", "u.id"),
            Map.entry("username", "LOWER(u.username)"),
            Map.entry("name", "LOWER(u.name)"),
            Map.entry("catchment", "LOWER(c.name)"),
            Map.entry("catchmentId", "LOWER(c.name)"),
            Map.entry("email", "LOWER(u.email)"),
            Map.entry("phoneNumber", "LOWER(u.phone_number)"),
            Map.entry("userGroups", "LOWER(fg.first_group_name)"),
            Map.entry("status", STATUS_EXPR),
            Map.entry("lastSyncTime", "ls.last_sync_time"),
            Map.entry("appVersion", "LOWER(ls.app_version)"),
            Map.entry("database", DATABASE_EXPR)
    );

    private static final Set<String> NULLABLE_SORTS = Set.of(
            "name", "catchment", "catchmentId", "email", "phoneNumber",
            "userGroups", "lastSyncTime", "appVersion", "database"
    );

    private static final String FROM_AND_JOINS =
            " FROM users u " +
            " LEFT JOIN catchment c ON c.id = u.catchment_id " +
            " LEFT JOIN LATERAL ( " +
            "     SELECT MIN(g.name) AS first_group_name " +
            "     FROM user_group ug " +
            "     JOIN groups g ON g.id = ug.group_id AND g.is_voided = false " +
            "     WHERE ug.user_id = u.id AND ug.is_voided = false " +
            " ) fg ON TRUE " +
            " LEFT JOIN LATERAL ( " +
            "     SELECT st.id AS telemetry_id, " +
            "            COALESCE(st.sync_end_time, st.sync_start_time) AS last_sync_time, " +
            "            st.app_version, " +
            "            st.app_info->>'activeBackend' AS active_backend " +
            "     FROM sync_telemetry st " +
            "     WHERE st.user_id = u.id " +
            "     ORDER BY COALESCE(st.sync_end_time, st.sync_start_time) DESC NULLS LAST, st.id DESC " +
            "     LIMIT 1 " +
            " ) ls ON TRUE ";

    @PersistenceContext
    private EntityManager entityManager;

    public Page<UserListContract> findUsers(Long organisationId,
                                            String username,
                                            String name,
                                            String email,
                                            String phoneNumber,
                                            String status,
                                            String database,
                                            Integer lastSyncWithinDays,
                                            Integer lastSyncOlderThanDays,
                                            Pageable pageable) {
        StringBuilder where = new StringBuilder(" WHERE u.organisation_id = :organisationId ");
        Map<String, Object> params = new HashMap<>();
        params.put("organisationId", organisationId);

        addLikeFilter(where, params, "UPPER(u.username)", "username", username, true);
        addLikeFilter(where, params, "UPPER(u.name)", "name", name, true);
        addLikeFilter(where, params, "UPPER(u.email)", "email", email, true);
        addLikeFilter(where, params, "u.phone_number", "phoneNumber", phoneNumber, false);
        addStatusFilter(where, status);
        addDatabaseFilter(where, database);
        addDaysFilter(where, params, "lastSyncWithinDays", lastSyncWithinDays, ">=");
        addDaysFilter(where, params, "lastSyncOlderThanDays", lastSyncOlderThanDays, "<");

        long total = ((Number) createNativeQuery("SELECT COUNT(*) " + FROM_AND_JOINS + where, params)
                .getSingleResult()).longValue();
        if (total == 0) {
            return new PageImpl<>(Collections.emptyList(), pageable, 0);
        }

        String dataSql = "SELECT u.id, c.name, ls.last_sync_time, ls.app_version, " + DATABASE_EXPR +
                FROM_AND_JOINS + where + buildOrderBy(pageable.getSort());
        Query dataQuery = createNativeQuery(dataSql, params);
        if (pageable.isPaged()) {
            dataQuery.setFirstResult((int) pageable.getOffset());
            dataQuery.setMaxResults(pageable.getPageSize());
        }

        @SuppressWarnings("unchecked")
        List<Object[]> rows = dataQuery.getResultList();
        Map<Long, User> usersById = loadUsersById(rows.stream().map(r -> ((Number) r[0]).longValue()).toList());

        List<UserListContract> results = new ArrayList<>(rows.size());
        for (Object[] row : rows) {
            User user = usersById.get(((Number) row[0]).longValue());
            if (user != null) {
                results.add(UserListContract.from(user, (String) row[1], toDateTime(row[2]), (String) row[3], (String) row[4]));
            }
        }
        return new PageImpl<>(results, pageable, total);
    }

    private Query createNativeQuery(String sql, Map<String, Object> params) {
        Query query = entityManager.createNativeQuery(sql);
        params.forEach(query::setParameter);
        return query;
    }

    private void addLikeFilter(StringBuilder where, Map<String, Object> params,
                               String column, String key, String value, boolean upperCase) {
        if (!StringUtils.hasText(value)) return;
        where.append(" AND ").append(column).append(" LIKE :").append(key).append(" ");
        params.put(key, "%" + (upperCase ? value.toUpperCase(Locale.ROOT) : value) + "%");
    }

    private void addDaysFilter(StringBuilder where, Map<String, Object> params,
                               String key, Integer days, String operator) {
        if (days == null || days < 0) return;
        where.append(" AND ls.last_sync_time ").append(operator).append(" :").append(key).append(" ");
        params.put(key, new Timestamp(DateTime.now().minusDays(days).getMillis()));
    }

    private void addStatusFilter(StringBuilder where, String status) {
        if (!StringUtils.hasText(status)) return;
        switch (status.trim().toUpperCase(Locale.ROOT)) {
            case "ACTIVE" -> where.append(" AND u.is_voided = false AND u.disabled_in_cognito = false ");
            case "DISABLED" -> where.append(" AND u.is_voided = false AND u.disabled_in_cognito = true ");
            case "DELETED" -> where.append(" AND u.is_voided = true ");
        }
    }

    private void addDatabaseFilter(StringBuilder where, String database) {
        if (!StringUtils.hasText(database)) return;
        switch (database.trim().toUpperCase(Locale.ROOT)) {
            case "SQLITE" -> where.append(" AND ls.telemetry_id IS NOT NULL AND LOWER(ls.active_backend) = 'sqlite' ");
            case "OLD" -> where.append(" AND ls.telemetry_id IS NOT NULL AND (ls.active_backend IS NULL OR LOWER(ls.active_backend) <> 'sqlite') ");
            case "NEVER_SYNCED" -> where.append(" AND ls.telemetry_id IS NULL ");
        }
    }

    static String buildOrderBy(Sort sort) {
        if (sort == null || sort.isUnsorted()) return " ORDER BY u.id DESC ";

        List<String> clauses = new ArrayList<>();
        boolean hasId = false;
        String primaryDirection = "ASC";
        for (Sort.Order order : sort) {
            String column = SORT_COLUMNS.get(order.getProperty());
            if (column == null) continue;
            String direction = order.isAscending() ? "ASC" : "DESC";
            if (clauses.isEmpty()) primaryDirection = direction;
            if ("id".equals(order.getProperty())) hasId = true;
            clauses.add(column + " " + direction + (NULLABLE_SORTS.contains(order.getProperty()) ? " NULLS LAST" : ""));
        }
        if (clauses.isEmpty()) return " ORDER BY u.id DESC ";
        if (!hasId) clauses.add("u.id " + primaryDirection);
        return " ORDER BY " + String.join(", ", clauses) + " ";
    }

    private Map<Long, User> loadUsersById(List<Long> userIds) {
        if (userIds.isEmpty()) return Collections.emptyMap();
        List<User> users = entityManager
                .createQuery("SELECT DISTINCT u FROM User u LEFT JOIN FETCH u.userGroups ug LEFT JOIN FETCH ug.group WHERE u.id IN :ids", User.class)
                .setParameter("ids", userIds)
                .getResultList();
        Map<Long, User> map = new HashMap<>(users.size());
        users.forEach(u -> map.put(u.getId(), u));
        return map;
    }

    private DateTime toDateTime(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Timestamp ts) return new DateTime(ts.getTime());
        return DateTime.parse(raw.toString());
    }
}
