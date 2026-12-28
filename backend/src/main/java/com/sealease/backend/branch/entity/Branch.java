package com.sealease.backend.branch.entity;

import com.sealease.backend.branch.dto.BranchRequest;
import com.sealease.backend.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.UUID;

/** One of the company's branches. Deactivated, never deleted: people stay linked to it. */
@Entity
@Table(name = "branches")
public class Branch extends BaseEntity {

	@Column(name = "code", nullable = false, length = 20)
	private String code;

	@Column(name = "name", nullable = false, length = 100)
	private String name;

	@Column(name = "address", nullable = false, length = 500)
	private String address;

	@Column(name = "city", length = 100)
	private String city;

	@Column(name = "district", length = 100)
	private String district;

	@Column(name = "state", length = 100)
	private String state;

	@Column(name = "contact_phone", length = 20)
	private String contactPhone;

	@Column(name = "opened_on")
	private LocalDate openedOn;

	/** The company's one Head Office: always active, and where investors belong until they are put elsewhere. */
	@Column(name = "head_office", nullable = false, updatable = false)
	private boolean headOffice;

	@Column(name = "active", nullable = false)
	private boolean active;

	/** Null for the Head Office, which the database made. */
	@Column(name = "created_by", updatable = false)
	private UUID createdBy;

	protected Branch() {
	}

	public Branch(UUID createdBy, BranchRequest details) {
		this.createdBy = createdBy;
		this.active = true;
		update(details);
	}

	public void update(BranchRequest details) {
		this.code = details.code();
		this.name = details.name().strip();
		this.address = details.address().strip();
		this.city = blankToNull(details.city());
		this.district = blankToNull(details.district());
		this.state = blankToNull(details.state());
		this.contactPhone = blankToNull(details.contactPhone());
		this.openedOn = details.openedOn();
	}

	public void setActive(boolean active) {
		this.active = active;
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

	public String getCode() {
		return code;
	}

	public String getName() {
		return name;
	}

	public String getAddress() {
		return address;
	}

	public String getCity() {
		return city;
	}

	public String getDistrict() {
		return district;
	}

	public String getState() {
		return state;
	}

	public String getContactPhone() {
		return contactPhone;
	}

	public LocalDate getOpenedOn() {
		return openedOn;
	}

	public boolean isHeadOffice() {
		return headOffice;
	}

	public boolean isActive() {
		return active;
	}

}
