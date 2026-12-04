package fr.robie.craftengineconverter.utils.loots;

public abstract class ItemLoot {
    private final int minAmount;
    private final int maxAmount;
    private final float probability;
    /** Nexo's in_explosion: this loot also drops, whole, when an explosion breaks the block. */
    private boolean inExplosion;


    public ItemLoot(int minAmount, int maxAmount, float probability) {
        this.minAmount = minAmount;
        this.maxAmount = maxAmount;
        this.probability = probability;
    }


    public float getProbability() {
        return this.probability;
    }

    public int getMaxAmount() {
        return this.maxAmount;
    }

    public int getMinAmount() {
        return this.minAmount;
    }

    public boolean isInExplosion() {
        return this.inExplosion;
    }

    public ItemLoot setInExplosion(boolean inExplosion) {
        this.inExplosion = inExplosion;
        return this;
    }

    public abstract String getItemName();
}
