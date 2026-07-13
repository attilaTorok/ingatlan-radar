package dev.attilatorok.radar.ui.entity;

/**
 * Represents the user-assigned state of a property listing card.
 *
 * <ul>
 *   <li>{@code null} – untouched; shown in the default "Active" view.</li>
 *   <li>{@code HIGHLIGHTED} – starred by the user; shown in both "Active" and
 *       the dedicated "Highlighted" filter view.</li>
 *   <li>{@code DISCARDED} – dismissed by the user; hidden from all default views.</li>
 * </ul>
 */
public enum ListingStatus {
    HIGHLIGHTED,
    DISCARDED
}

