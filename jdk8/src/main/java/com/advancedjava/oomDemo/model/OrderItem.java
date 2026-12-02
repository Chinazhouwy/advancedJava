package com.advancedjava.oomDemo.model;

/**
 * 订单明细行 —— 真实订单里一条 SKU 一行。
 *
 * <p>故意保留 {@code skuName}、{@code promotionId} 这类冗余字段，
 * 因为线上很多内存问题就来自"为了少查一次库，把整行快照塞进对象里"。
 */
public class OrderItem {

    private final String skuId;
    private final String skuName;
    private final int quantity;
    private final long priceFen;
    private final String promotionId;

    public OrderItem(String skuId, String skuName, int quantity, long priceFen, String promotionId) {
        this.skuId = skuId;
        this.skuName = skuName;
        this.quantity = quantity;
        this.priceFen = priceFen;
        this.promotionId = promotionId;
    }

    public String getSkuId() {
        return skuId;
    }

    public String getSkuName() {
        return skuName;
    }

    public int getQuantity() {
        return quantity;
    }

    public long getPriceFen() {
        return priceFen;
    }

    public String getPromotionId() {
        return promotionId;
    }
}
