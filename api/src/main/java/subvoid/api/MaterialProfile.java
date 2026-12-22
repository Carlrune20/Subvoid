package subvoid.api;

/**
 * How a block breaks, looks and sounds.
 *
 * @param breachTier explosives and bullets below this tier do nothing
 * @param toughness damage the block takes before it breaks, once the tier is met
 * @param reflectivity 0 to 1, how strongly it mirrors light
 * @param roughness 0 is polished and 1 is matte
 * @param wetness 0 to 1, how readily it takes on a wet look
 * @param absorbLow share of low-pitched sound it soaks up, 0 to 1
 * @param absorbMid the same for the middle band
 * @param absorbHigh the same for the high band
 * @param soundLoss decibels lost by sound passing through one block of it
 */
public record MaterialProfile(int breachTier, float toughness, float reflectivity, float roughness, float wetness,
        float absorbLow, float absorbMid, float absorbHigh, float soundLoss) {
    public MaterialProfile {
        for (float share : new float[] {reflectivity, roughness, wetness, absorbLow, absorbMid, absorbHigh})
            if (!(share >= 0 && share <= 1)) throw new IllegalArgumentException("Expected a value from 0 to 1, got " + share);
        if (breachTier < 0 || !(toughness >= 0) || !(soundLoss >= 0)) throw new IllegalArgumentException("Negative material value");
    }
}
