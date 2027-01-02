package subvoid.sim.faction;

/**
 * Someone who belongs to a group.
 *
 * @param number their place in the list of their site, from 0
 * @param site the id of that site
 * @param handle the name they go by
 */
public record Member(int number, long site, String handle, Rank rank, Duty duty) {}
