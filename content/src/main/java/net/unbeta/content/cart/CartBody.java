package net.unbeta.content.cart;

/**
 * A minecart body sat on a chassis: an iron or wooden body, and how worn a wooden one is. The carts made of a body on a
 * chassis (UnbetaMinecartEntity, UnbetaChestCartEntity, UnbetaFurnaceCartEntity) all carry this.
 */
public interface CartBody {

    /** Carts.IRON or Carts.WOOD. */
    int unbeta$material();

    void unbeta$setMaterial(int material);

    /** How worn a wooden body is, from 0 (new) to Carts.WOOD_WEAR (falls apart). */
    int unbeta$wear();

    void unbeta$setWear(int wear);

    /** Blocks travelled since the body last wore a little. */
    double unbeta$travelled();

    void unbeta$setTravelled(double travelled);
}
