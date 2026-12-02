package com.advancedjava.oomDemo.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 订单实体 —— 模拟真实业务里的订单对象。
 *
 * <p>刻意做得"重"一点：带明细列表、收货地址、流转轨迹，
 * 单个订单 retained size 有几百字节到几 KB，
 * 这样 heap dump 里的对象图才接近真实生产，而不是一个光秃秃的 byte[]。
 */
public class Order {

    private final String orderNo;
    private final long userId;
    private final long amountFen;
    private final long createTime;
    private final String receiverAddress;
    private final String remark;

    /** 订单明细，真实订单平均 2~5 条。 */
    private final List<OrderItem> items = new ArrayList<OrderItem>();

    /** 状态流转轨迹，真实系统里用来做审计和对账。 */
    private final List<String> traceLog = new ArrayList<String>();

    private String status = "CREATED";

    public Order(String orderNo, long userId, long amountFen, long createTime,
                 String receiverAddress, String remark) {
        this.orderNo = orderNo;
        this.userId = userId;
        this.amountFen = amountFen;
        this.createTime = createTime;
        this.receiverAddress = receiverAddress;
        this.remark = remark;
    }

    public void addItem(OrderItem item) {
        items.add(item);
    }

    public void addTrace(String node) {
        traceLog.add(node + "@" + System.currentTimeMillis());
    }

    public String getOrderNo() {
        return orderNo;
    }

    public long getUserId() {
        return userId;
    }

    public long getAmountFen() {
        return amountFen;
    }

    public long getCreateTime() {
        return createTime;
    }

    public List<OrderItem> getItems() {
        return items;
    }

    public List<String> getTraceLog() {
        return traceLog;
    }

    public String getReceiverAddress() {
        return receiverAddress;
    }

    public String getRemark() {
        return remark;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
