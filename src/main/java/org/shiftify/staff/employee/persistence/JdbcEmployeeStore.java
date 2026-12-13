package org.shiftify.staff.employee.persistence;

import org.jspecify.annotations.Nullable;
import org.shiftify.staff.employee.application.EmployeeStore;
import org.shiftify.staff.employee.application.UnknownCursor;
import org.shiftify.staff.employee.domain.Employee;
import org.shiftify.staff.employee.domain.Role;
import org.shiftify.staff.employee.domain.Seniority;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Repository
class JdbcEmployeeStore implements EmployeeStore {
    private static final String COLUMNS =
            "id, name, email, role, seniority, contract_hours_per_week, department_ids, skill_ids";

    private final JdbcClient jdbc;
    private final Tenant tenant;

    JdbcEmployeeStore(JdbcClient jdbc, Tenant tenant) {
        this.jdbc = jdbc;
        this.tenant = tenant;
    }

    @Override
    public boolean insert(UUID orgId, Employee employee) {
        tenant.use(orgId);
        return jdbc.sql("""
                        INSERT INTO employees (org_id, %s)
                        VALUES (:orgId, :id, :name, :email, :role, :seniority, :hours,
                                CAST(:departments AS uuid[]), CAST(:skills AS uuid[]))
                        ON CONFLICT (org_id, email) DO NOTHING
                        """.formatted(COLUMNS))
                .param("orgId", orgId)
                .param("id", employee.id())
                .param("name", employee.name())
                .param("email", employee.email())
                .param("role", employee.role().value())
                .param("seniority", employee.seniority().value())
                .param("hours", employee.contractHoursPerWeek())
                .param("departments", arrayLiteral(employee.departmentIds()))
                .param("skills", arrayLiteral(employee.skillIds()))
                .update() == 1;
    }

    @Override
    public Optional<Employee> find(UUID orgId, UUID id) {
        tenant.use(orgId);
        return jdbc.sql("SELECT %s FROM employees WHERE id = :id".formatted(COLUMNS))
                .param("id", id)
                .query(JdbcEmployeeStore::employee)
                .optional();
    }

    @Override
    public List<Employee> page(UUID orgId, @Nullable UUID after, int limit) {
        tenant.use(orgId);
        if (after == null) {
            return jdbc.sql("SELECT %s FROM employees ORDER BY lower(name), id LIMIT :limit".formatted(COLUMNS))
                    .param("limit", limit)
                    .query(JdbcEmployeeStore::employee)
                    .list();
        }
        var sortName = jdbc.sql("SELECT lower(name) FROM employees WHERE id = :id")
                .param("id", after)
                .query(String.class)
                .optional()
                .orElseThrow(UnknownCursor::new);
        return jdbc.sql("""
                        SELECT %s FROM employees
                        WHERE (lower(name), id) > (:sortName, :after)
                        ORDER BY lower(name), id LIMIT :limit
                        """.formatted(COLUMNS))
                .param("sortName", sortName)
                .param("after", after)
                .param("limit", limit)
                .query(JdbcEmployeeStore::employee)
                .list();
    }

    private static Employee employee(ResultSet row, int number) throws SQLException {
        return new Employee(
                row.getObject("id", UUID.class),
                row.getString("name"),
                row.getString("email"),
                Role.parse(row.getString("role")),
                Seniority.parse(row.getString("seniority")),
                row.getBigDecimal("contract_hours_per_week"),
                uuids(row.getArray("department_ids")),
                uuids(row.getArray("skill_ids")));
    }

    private static List<UUID> uuids(Array array) throws SQLException {
        return Arrays.stream((Object[]) array.getArray()).map(UUID.class::cast).toList();
    }

    private static String arrayLiteral(List<UUID> ids) {
        return ids.stream().map(UUID::toString).collect(Collectors.joining(",", "{", "}"));
    }
}
