package com.npdinfosgroup.api.history.persistence.query;

import com.npdinfosgroup.api.history.persistence.entity.HistoryEntryType;

/**
 * How many entries of one type a collaborator has, for the counts of the timeline filters.
 *
 * @param type type of entry
 * @param total number of entries of that type
 */
public record TypeCount(HistoryEntryType type, long total) {
}
