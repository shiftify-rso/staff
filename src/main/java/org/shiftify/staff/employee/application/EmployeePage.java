package org.shiftify.staff.employee.application;

import org.shiftify.staff.employee.domain.Employee;

import java.util.List;

public record EmployeePage(List<Employee> employees, boolean hasMore) {
}
