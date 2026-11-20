package com.mergemate.service.ai;

/**
 * Everything the AI gets for one review. All text is already masked.
 * @param changedMethods e.g. "PriceCalculator.calculateTotal(Cart cart, Coupon coupon)", or "none"
 * @param context        related code labelled [C1], [C2] ... or "none" (filled in Phase 6)
 */
public record ReviewPrompt(String title, String diff, String changedMethods, String context) {}
