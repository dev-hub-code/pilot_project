package com.sealease.backend.branch.dto;

import java.util.List;

/**
 * Where an employee works.
 *
 * @param headOffice they see every branch; {@code branches} is then empty
 */
public record MyBranches(boolean headOffice, List<BranchRef> branches) {
}
