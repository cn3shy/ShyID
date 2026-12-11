package com.shyid.points.dto;

/**
 * Daily check-in (「亮一下」). A replay inside the same Asia/Shanghai day
 * returns checkedIn=false with the existing balance, never double-credits.
 */
public record CheckinResponse(boolean checkedIn, long reward, long balance) {
}
