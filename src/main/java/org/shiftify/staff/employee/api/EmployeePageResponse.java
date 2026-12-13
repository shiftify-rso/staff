package org.shiftify.staff.employee.api;

import org.shiftify.staff.employee.application.EmployeePage;

import java.util.List;

record EmployeePageResponse(List<Item> items, boolean hasMore) {
    record Item(String cursor, EmployeeResponse employee) {
    }

    static EmployeePageResponse of(EmployeePage page) {
        var items = page.employees().stream()
                .map(employee -> new Item(Cursor.of(employee.id()), EmployeeResponse.of(employee)))
                .toList();
        return new EmployeePageResponse(items, page.hasMore());
    }
}
