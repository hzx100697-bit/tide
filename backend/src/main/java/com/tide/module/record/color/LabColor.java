package com.tide.module.record.color;

/**
 * CIE L*a*b* 颜色值（D65 白点）。
 *
 * @param l 明度 0~100
 * @param a 绿-红轴，负为绿、正为红
 * @param b 蓝-黄轴，负为蓝、正为黄
 */
public record LabColor(double l, double a, double b) {

    public double distanceTo(LabColor other) {
        return ColorSpace.deltaE76(this, other);
    }
}
