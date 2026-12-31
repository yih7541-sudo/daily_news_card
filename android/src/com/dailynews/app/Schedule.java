package com.dailynews.app;

import java.util.Calendar;
import java.util.TimeZone;

/** 확인 시각: 평일 08:30, 23:10 (한국 시간). */
final class Schedule {
    private static final int[][] TIMES = {{8, 30}, {23, 10}};

    private Schedule() {}

    static long next(long now) {
        for (int d = 0; ; d++) for (int[] t : TIMES) {
            Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Seoul"));
            c.setTimeInMillis(now);
            c.add(Calendar.DATE, d);
            c.set(Calendar.HOUR_OF_DAY, t[0]);
            c.set(Calendar.MINUTE, t[1]);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            int w = c.get(Calendar.DAY_OF_WEEK);
            if (w != Calendar.SATURDAY && w != Calendar.SUNDAY && c.getTimeInMillis() > now) return c.getTimeInMillis();
        }
    }
}
