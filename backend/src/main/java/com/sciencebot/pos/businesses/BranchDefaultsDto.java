package com.sciencebot.pos.businesses;

/** Contact and tax data of the main store, offered as the starting values of a new branch. */
public record BranchDefaultsDto(String name, String email, String phone, String address, String taxId) {}
