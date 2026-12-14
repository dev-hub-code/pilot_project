package com.sealease.backend.privacy.breach;

/** @param recipients the number of people the sender saw it would go to; refused if that is no longer right */
public record SendBreachNotice(int recipients) {
}
