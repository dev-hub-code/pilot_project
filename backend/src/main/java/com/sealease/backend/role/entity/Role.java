package com.sealease.backend.role.entity;

import com.sealease.backend.common.persistence.BaseEntity;
import com.sealease.backend.permission.entity.Permission;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;

import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "roles")
public class Role extends BaseEntity {

	@Column(name = "name", nullable = false, length = 64, updatable = false)
	private String name;

	@Column(name = "description", nullable = false)
	private String description;

	@Column(name = "system", nullable = false, updatable = false)
	private boolean system;

	@Column(name = "department_id")
	private java.util.UUID departmentId;

	/** Cannot be edited or deleted by anyone: the role that can always recover the platform. */
	@Column(name = "protected_role", nullable = false, updatable = false)
	private boolean protectedRole;

	/** Its holders see only the branches they work at, and it holds only {@code PermissionCode.isAllowedAtBranch}. */
	@Column(name = "branch_role", nullable = false, updatable = false)
	private boolean branchRole;

	/** Replaced by a newer role: whoever has it keeps it, nobody new is given it. */
	@Column(name = "retired", nullable = false, updatable = false)
	private boolean retired;

	@ManyToMany
	@JoinTable(name = "role_permissions",
			joinColumns = @JoinColumn(name = "role_id"),
			inverseJoinColumns = @JoinColumn(name = "permission_id"))
	private Set<Permission> permissions = new HashSet<>();

	protected Role() {
	}

	public Role(String name, String description, Set<Permission> permissions) {
		this.name = name;
		this.description = description;
		this.system = false;
		this.permissions = new HashSet<>(permissions);
	}

	public java.util.UUID getDepartmentId() {
		return departmentId;
	}

	public void setDepartmentId(java.util.UUID value) {
		this.departmentId = value;
	}

	public boolean isBranchRole() {
		return branchRole;
	}

	public boolean isRetired() {
		return retired;
	}

	public boolean isProtectedRole() {
		return protectedRole;
	}

	public void update(String description, Set<Permission> permissions) {
		this.description = description;
		this.permissions.clear();
		this.permissions.addAll(permissions);
	}

	public String getName() {
		return name;
	}

	public String getDescription() {
		return description;
	}

	public boolean isSystem() {
		return system;
	}

	public Set<Permission> getPermissions() {
		return Set.copyOf(permissions);
	}

}
