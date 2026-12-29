package com.ahmed.zenallinone;

import android.Manifest;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;

/**
 * Opt-in bridge to the phone's calendars via CalendarContract.
 *
 * Nothing here runs unless the owner turned sync on in the calendar screen AND
 * granted READ/WRITE_CALENDAR. Every entry point re-checks permission,
 * closes its cursor, and swallows provider errors — a broken calendar
 * provider must degrade to "offline only", never crash Orbit.
 *
 * Google (or any account) calendars that Android syncs to the phone show
 * up here automatically, because they live in the same provider.
 *
 * v3: device events are editable in Orbit. Updates/deletes go straight to
 * CalendarContract.Events by event id, so the phone/Google calendar stays
 * the source of truth and changes sync back to the account.
 *
 * Recurring events: Orbit edits the whole series (the master row) only,
 * after an explicit warning in the UI. Exception (single-occurrence)
 * editing via Events.CONTENT_EXCEPTION_URI is deliberately NOT done:
 * creating a correct exception needs ORIGINAL_ID / ORIGINAL_INSTANCE_TIME /
 * ORIGINAL_ALL_DAY bookkeeping plus cancelled-instance handling, and a
 * mistake silently corrupts the series in the user's real calendar.
 * Series editing is the safe, predictable contract.
 */
public final class CalendarSync {
    private CalendarSync() {}

    /** One calendar account on the phone (e.g. a Google calendar). */
    public static final class CalInfo {
        public long id;
        public String name = "";
        public String account = "";
        public int color;
        /** True when Orbit may insert events (access level contributor+). */
        public boolean writable;
        public boolean primary;
    }

    /**
     * One occurrence of a device-calendar event (recurring already expanded
     * by Instances), or — from {@link #loadEvent} — the master row itself.
     * For an occurrence, begin/end are that instance's times; for a master
     * row they are DTSTART / DTSTART+duration (recurring) or DTEND.
     */
    public static final class DeviceEvent {
        public long eventId = -1;
        public long calendarId = -1;
        public String title = "";
        public String desc = "";
        public String location = "";
        public String calendarName = "";
        public String account = "";
        /** Epoch millis. For all-day events this is UTC midnight of the day. */
        public long begin;
        /** Epoch millis, exclusive for all-day events. */
        public long end;
        public boolean allDay;
        public int color;
        /** RRULE/RDATE present on the master row. */
        public boolean recurring;
        public String rrule = "";
        /** EVENT_TIMEZONE of the master row ("" if unknown). */
        public String timezone = "";
        /** EVENT_END_TIMEZONE of the master row ("" if unknown). */
        public String endTimezone = "";
        /** CALENDAR_ACCESS_LEVEL of the owning calendar, -1 if unknown. */
        public int accessLevel = -1;
        /** Access level allows writing (contributor or above). */
        public boolean writable;
    }

    // ---- Permission checks (never request here; the UI owns opt-in) ----

    public static boolean hasRead(Context c) {
        return c.checkSelfPermission(Manifest.permission.READ_CALENDAR)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasWrite(Context c) {
        return c.checkSelfPermission(Manifest.permission.WRITE_CALENDAR)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasBoth(Context c) {
        return hasRead(c) && hasWrite(c);
    }

    // ---- Calendars ----

    /** All calendars on the phone, primary + writable first. Empty if no permission. */
    public static List<CalInfo> listCalendars(Context c) {
        List<CalInfo> out = new ArrayList<>();
        if (!hasRead(c)) return out;
        Cursor cur = null;
        try {
            String[] proj = {
                    CalendarContract.Calendars._ID,
                    CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                    CalendarContract.Calendars.ACCOUNT_NAME,
                    CalendarContract.Calendars.CALENDAR_COLOR,
                    CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
                    CalendarContract.Calendars.IS_PRIMARY,
            };
            cur = c.getContentResolver().query(
                    CalendarContract.Calendars.CONTENT_URI, proj, null, null,
                    CalendarContract.Calendars.CALENDAR_DISPLAY_NAME + " ASC");
            if (cur == null) return out;
            while (cur.moveToNext()) {
                CalInfo info = new CalInfo();
                info.id = cur.getLong(0);
                info.name = orEmpty(cur.getString(1));
                info.account = orEmpty(cur.getString(2));
                info.color = cur.getInt(3);
                info.writable = Pure.accessWritable(cur.getInt(4));
                info.primary = !cur.isNull(5) && cur.getInt(5) != 0;
                if (info.name.isEmpty()) info.name = "Calendar";
                out.add(info);
            }
        } catch (Exception ignored) {
            // Provider missing/blocked: behave as if there are no calendars.
        } finally {
            if (cur != null) cur.close();
        }
        Collections.sort(out, (x, y) -> {
            if (x.primary != y.primary) return x.primary ? -1 : 1;
            if (x.writable != y.writable) return x.writable ? -1 : 1;
            return x.name.compareToIgnoreCase(y.name);
        });
        return out;
    }

    /** True if the calendar's access level permits writing. False if unknown. */
    public static boolean isCalendarWritable(Context c, long calendarId) {
        if (!hasRead(c) || calendarId < 0) return false;
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(
                    ContentUris.withAppendedId(
                            CalendarContract.Calendars.CONTENT_URI, calendarId),
                    new String[]{CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL},
                    null, null, null);
            return cur != null && cur.moveToFirst()
                    && Pure.accessWritable(cur.getInt(0));
        } catch (Exception ignored) {
            return false;
        } finally {
            if (cur != null) cur.close();
        }
    }

    // ---- Events ----

    /**
     * Occurrences overlapping [startMs, endMs), recurring events expanded
     * by the provider via Instances. Sorted by begin. Empty if no permission.
     */
    public static List<DeviceEvent> eventsInRange(Context c, long startMs, long endMs) {
        List<DeviceEvent> out = new ArrayList<>();
        if (!hasRead(c) || endMs <= startMs) return out;
        Uri.Builder b = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(b, startMs);
        ContentUris.appendId(b, endMs);
        Uri uri = b.build();
        try {
            queryInstances(c, uri, true, out);
        } catch (Exception extendedFailed) {
            // Some OEM providers reject the wider projection. Never lose the
            // whole device layer over it: retry with the v2 column set
            // (events then open read-only-ish, without id/location/rrule,
            // and loadEvent fills the gaps when an id is present).
            out.clear();
            try {
                queryInstances(c, uri, false, out);
            } catch (Exception ignored) {
                out.clear();
            }
        }
        return out;
    }

    private static void queryInstances(Context c, Uri uri, boolean extended,
                                       List<DeviceEvent> out) {
        String[] proj = extended ? new String[]{
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.DESCRIPTION,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY,
                CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
                CalendarContract.Instances.CALENDAR_COLOR,
                CalendarContract.Instances.CALENDAR_ID,
                CalendarContract.Instances.EVENT_ID,
                CalendarContract.Instances.EVENT_LOCATION,
                CalendarContract.Instances.RRULE,
                CalendarContract.Instances.RDATE,
                CalendarContract.Instances.EVENT_TIMEZONE,
                CalendarContract.Instances.CALENDAR_ACCESS_LEVEL,
        } : new String[]{
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.DESCRIPTION,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY,
                CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
                CalendarContract.Instances.CALENDAR_COLOR,
                CalendarContract.Instances.CALENDAR_ID,
        };
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(uri, proj, null, null,
                    CalendarContract.Instances.BEGIN + " ASC");
            if (cur == null) return;
            while (cur.moveToNext()) {
                DeviceEvent ev = new DeviceEvent();
                ev.title = orEmpty(cur.getString(0));
                ev.desc = orEmpty(cur.getString(1));
                ev.begin = cur.getLong(2);
                ev.end = cur.getLong(3);
                ev.allDay = !cur.isNull(4) && cur.getInt(4) != 0;
                ev.calendarName = orEmpty(cur.getString(5));
                ev.color = cur.getInt(6);
                ev.calendarId = cur.getLong(7);
                if (extended) {
                    ev.eventId = cur.isNull(8) ? -1 : cur.getLong(8);
                    ev.location = orEmpty(cur.getString(9));
                    ev.rrule = orEmpty(cur.getString(10));
                    ev.recurring = Pure.isRecurring(
                            ev.rrule, orEmpty(cur.getString(11)));
                    ev.timezone = orEmpty(cur.getString(12));
                    ev.accessLevel = cur.isNull(13) ? -1 : cur.getInt(13);
                    ev.writable = Pure.accessWritable(ev.accessLevel);
                }
                if (ev.title.isEmpty()) ev.title = "(No title)";
                if (ev.calendarName.isEmpty()) ev.calendarName = "Phone calendar";
                if (ev.end < ev.begin) ev.end = ev.begin;
                out.add(ev);
            }
        } finally {
            if (cur != null) cur.close();
        }
    }

    /**
     * Load the master row for an event id (title, desc, location, DTSTART,
     * DTEND/DURATION, all-day, timezones, RRULE, calendar name/account,
     * access level). For a recurring series this is the series definition,
     * NOT the tapped occurrence — the editor must show these dates when it
     * edits the series, or saving would move/truncate the series.
     * Returns null if unreadable (no permission, deleted, provider error).
     */
    public static DeviceEvent loadEvent(Context c, long eventId) {
        if (!hasRead(c) || eventId < 0) return null;
        try {
            return loadEventInternal(c, eventId, true);
        } catch (Exception extendedFailed) {
            // Provider rejected calendar/account columns on the Events URI:
            // retry with event columns only rather than losing the master
            // row (which would block recurring edits entirely).
            try {
                return loadEventInternal(c, eventId, false);
            } catch (Exception ignored) {
                return null;
            }
        }
    }

    private static DeviceEvent loadEventInternal(Context c, long eventId,
                                                 boolean extended) {
        Cursor cur = null;
        try {
            String[] proj = extended ? new String[]{
                    CalendarContract.Events.TITLE,
                    CalendarContract.Events.DESCRIPTION,
                    CalendarContract.Events.EVENT_LOCATION,
                    CalendarContract.Events.DTSTART,
                    CalendarContract.Events.DTEND,
                    CalendarContract.Events.DURATION,
                    CalendarContract.Events.ALL_DAY,
                    CalendarContract.Events.EVENT_TIMEZONE,
                    CalendarContract.Events.EVENT_END_TIMEZONE,
                    CalendarContract.Events.RRULE,
                    CalendarContract.Events.RDATE,
                    CalendarContract.Events.CALENDAR_ID,
                    CalendarContract.Events.CALENDAR_DISPLAY_NAME,
                    CalendarContract.Events.CALENDAR_COLOR,
                    CalendarContract.Events.CALENDAR_ACCESS_LEVEL,
                    CalendarContract.Events.ACCOUNT_NAME,
            } : new String[]{
                    CalendarContract.Events.TITLE,
                    CalendarContract.Events.DESCRIPTION,
                    CalendarContract.Events.EVENT_LOCATION,
                    CalendarContract.Events.DTSTART,
                    CalendarContract.Events.DTEND,
                    CalendarContract.Events.DURATION,
                    CalendarContract.Events.ALL_DAY,
                    CalendarContract.Events.EVENT_TIMEZONE,
                    CalendarContract.Events.EVENT_END_TIMEZONE,
                    CalendarContract.Events.RRULE,
                    CalendarContract.Events.RDATE,
                    CalendarContract.Events.CALENDAR_ID,
            };
            cur = c.getContentResolver().query(
                    ContentUris.withAppendedId(
                            CalendarContract.Events.CONTENT_URI, eventId),
                    proj, null, null, null);
            if (cur == null || !cur.moveToFirst()) return null;
            DeviceEvent ev = new DeviceEvent();
            ev.eventId = eventId;
            ev.title = orEmpty(cur.getString(0));
            ev.desc = orEmpty(cur.getString(1));
            ev.location = orEmpty(cur.getString(2));
            ev.begin = cur.isNull(3) ? 0 : cur.getLong(3);
            long dtend = cur.isNull(4) ? 0 : cur.getLong(4);
            String duration = orEmpty(cur.getString(5));
            ev.allDay = !cur.isNull(6) && cur.getInt(6) != 0;
            ev.timezone = orEmpty(cur.getString(7));
            ev.endTimezone = orEmpty(cur.getString(8));
            ev.rrule = orEmpty(cur.getString(9));
            ev.recurring = Pure.isRecurring(ev.rrule, orEmpty(cur.getString(10)));
            ev.calendarId = cur.isNull(11) ? -1 : cur.getLong(11);
            if (extended) {
                ev.calendarName = orEmpty(cur.getString(12));
                ev.color = cur.getInt(13);
                ev.accessLevel = cur.isNull(14) ? -1 : cur.getInt(14);
                ev.writable = Pure.accessWritable(ev.accessLevel);
                ev.account = orEmpty(cur.getString(15));
            }
            if (ev.title.isEmpty()) ev.title = "(No title)";
            if (ev.calendarName.isEmpty()) ev.calendarName = "Phone calendar";
            // Recurring rows carry DURATION instead of DTEND.
            ev.end = Pure.masterEndMillis(ev.begin, dtend, duration, ev.allDay);
            return ev;
        } finally {
            if (cur != null) cur.close();
        }
    }

    public static boolean isRecurring(DeviceEvent ev) {
        return ev != null && ev.recurring;
    }

    // ---- Writing ----

    /**
     * Insert one event into a device calendar.
     * For all-day events beginMs/endMs must be UTC midnights (end exclusive)
     * and the timezone is forced to UTC, as the provider requires.
     * Returns true on success.
     */
    public static boolean insertEvent(Context c, long calendarId, String title,
                                      String desc, long beginMs, long endMs,
                                      boolean allDay) {
        return insertEvent(c, calendarId, title, desc, "", beginMs, endMs, allDay);
    }

    public static boolean insertEvent(Context c, long calendarId, String title,
                                      String desc, String location,
                                      long beginMs, long endMs, boolean allDay) {
        if (!hasWrite(c)) return false;
        try {
            endMs = Pure.normalizeEnd(beginMs, endMs, allDay);
            ContentValues v = new ContentValues();
            v.put(CalendarContract.Events.CALENDAR_ID, calendarId);
            v.put(CalendarContract.Events.TITLE, title == null ? "" : title);
            v.put(CalendarContract.Events.DESCRIPTION, desc == null ? "" : desc);
            v.put(CalendarContract.Events.EVENT_LOCATION,
                    location == null ? "" : location);
            v.put(CalendarContract.Events.DTSTART, beginMs);
            v.put(CalendarContract.Events.DTEND, endMs);
            v.put(CalendarContract.Events.ALL_DAY, allDay ? 1 : 0);
            v.put(CalendarContract.Events.EVENT_TIMEZONE,
                    allDay ? "UTC" : TimeZone.getDefault().getID());
            Uri uri = c.getContentResolver().insert(
                    CalendarContract.Events.CONTENT_URI, v);
            return uri != null;
        } catch (Exception ignored) {
            return false;
        }
    }

    /**
     * Update an existing device event (the master row when recurring — the
     * whole series). beginMs/endMs are absolute epoch millis; for all-day
     * events they must be UTC midnights with end exclusive.
     *
     * Timezone: all-day forces UTC; timed events keep the event's existing
     * EVENT_TIMEZONE when known (the millis are absolute instants, so the
     * wall-clock the user picked is preserved regardless), falling back to
     * the device timezone only when the row had none.
     *
     * Recurring rows must carry DURATION and a null DTEND, so the edited
     * length is written as an RFC 5545 duration and DTEND is cleared;
     * non-recurring rows get DTEND and a cleared DURATION.
     *
     * Returns true when exactly the provider reports a row updated.
     * False = no WRITE_CALENDAR, invalid range, read-only calendar,
     * event gone, or provider error — the caller explains, never retries
     * blindly.
     */
    public static boolean updateEvent(Context c, long eventId, String title,
                                      String desc, String location,
                                      long beginMs, long endMs, boolean allDay,
                                      boolean recurring, String timezone,
                                      String endTimezone) {
        if (!hasWrite(c) || eventId < 0) return false;
        if (Pure.validate(title, beginMs, endMs, allDay) != null) return false;
        try {
            ContentValues v = new ContentValues();
            v.put(CalendarContract.Events.TITLE, title.trim());
            v.put(CalendarContract.Events.DESCRIPTION, desc == null ? "" : desc);
            v.put(CalendarContract.Events.EVENT_LOCATION,
                    location == null ? "" : location);
            v.put(CalendarContract.Events.DTSTART, beginMs);
            v.put(CalendarContract.Events.ALL_DAY, allDay ? 1 : 0);
            String tz = Pure.timezoneForWrite(allDay, timezone,
                    TimeZone.getDefault().getID());
            v.put(CalendarContract.Events.EVENT_TIMEZONE, tz);
            v.put(CalendarContract.Events.EVENT_END_TIMEZONE,
                    Pure.timezoneForWrite(allDay,
                            endTimezone == null || endTimezone.trim().isEmpty()
                                    ? timezone : endTimezone,
                            TimeZone.getDefault().getID()));
            if (recurring) {
                v.put(CalendarContract.Events.DURATION,
                        Pure.formatDuration(endMs - beginMs));
                v.putNull(CalendarContract.Events.DTEND);
            } else {
                v.put(CalendarContract.Events.DTEND, endMs);
                v.putNull(CalendarContract.Events.DURATION);
            }
            int rows = c.getContentResolver().update(
                    ContentUris.withAppendedId(
                            CalendarContract.Events.CONTENT_URI, eventId),
                    v, null, null);
            return rows > 0;
        } catch (Exception ignored) {
            return false;
        }
    }

    /**
     * Delete a device event by id. For a recurring series this deletes the
     * master row, i.e. the whole series — the UI must say so before calling.
     */
    public static boolean deleteEvent(Context c, long eventId) {
        if (!hasWrite(c) || eventId < 0) return false;
        try {
            int rows = c.getContentResolver().delete(
                    ContentUris.withAppendedId(
                            CalendarContract.Events.CONTENT_URI, eventId),
                    null, null);
            return rows > 0;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    // =====================================================================
    // Pure logic (no Android types) — unit-tested on the JVM in
    // tests/CalendarEditTest.java. Keep it that way: no ContentValues,
    // no Context, no CalendarContract calls in here.
    // =====================================================================
    public static final class Pure {
        private Pure() {}

        public static final long DAY_MS = 86400000L;
        public static final long HOUR_MS = 3600000L;

        /** CAL_ACCESS_CONTRIBUTOR. Contributor+ may write. */
        public static final int ACCESS_CONTRIBUTOR = 500;

        // decideEdit() outcomes
        public static final int EDIT_SINGLE = 0;
        public static final int EDIT_SERIES_CONFIRM = 1;
        public static final int EDIT_READ_ONLY = 2;
        public static final int EDIT_BLOCKED_NO_MASTER = 3;

        public static boolean accessWritable(int accessLevel) {
            return accessLevel >= ACCESS_CONTRIBUTOR;
        }

        public static boolean isRecurring(String rrule, String rdate) {
            return (rrule != null && !rrule.trim().isEmpty())
                    || (rdate != null && !rdate.trim().isEmpty());
        }

        /**
         * What tapping a device event may do. A recurring event whose
         * master row could not be loaded is blocked outright: editing it
         * from instance times would move the series start to the tapped
         * occurrence and silently drop earlier occurrences.
         */
        public static int decideEdit(boolean recurring, boolean writable,
                                     boolean masterLoaded) {
            if (!writable) return EDIT_READ_ONLY;
            if (!recurring) return EDIT_SINGLE;
            return masterLoaded ? EDIT_SERIES_CONFIRM : EDIT_BLOCKED_NO_MASTER;
        }

        /** Error message for the editor, or null when the event is valid. */
        public static String validate(String title, long beginMs, long endMs,
                                      boolean allDay) {
            if (title == null || title.trim().isEmpty()) {
                return "Give the event a title first";
            }
            if (endMs <= beginMs) {
                return allDay
                        ? "The end date can't be before the start date"
                        : "The end must be after the start";
            }
            return null;
        }

        /** Provider-safe end: never zero/negative length. */
        public static long normalizeEnd(long beginMs, long endMs, boolean allDay) {
            if (endMs > beginMs) return endMs;
            return beginMs + (allDay ? DAY_MS : HOUR_MS);
        }

        /** End of a master row: DTEND, else DTSTART+DURATION, else default. */
        public static long masterEndMillis(long beginMs, long dtendMs,
                                           String duration, boolean allDay) {
            if (dtendMs > beginMs) return dtendMs;
            long dur = parseDurationMillis(duration);
            if (dur > 0) return beginMs + dur;
            return beginMs + (allDay ? DAY_MS : HOUR_MS);
        }

        /**
         * EVENT_TIMEZONE to write. All-day events are UTC by provider rule;
         * timed events keep their existing zone when they have one.
         */
        public static String timezoneForWrite(boolean allDay, String existing,
                                              String deviceTz) {
            if (allDay) return "UTC";
            // Preserve whatever zone the row already carries (incl. UTC):
            // DTSTART/DTEND millis are absolute instants, so keeping the
            // label never shifts the event, and recurring series keep
            // expanding in their original zone across DST changes.
            if (existing != null && !existing.trim().isEmpty()) {
                return existing.trim();
            }
            return deviceTz == null || deviceTz.trim().isEmpty()
                    ? "UTC" : deviceTz.trim();
        }

        // ---- All-day UTC conversions (month is 0-based) ----

        /** UTC midnight of a calendar date: all-day DTSTART. */
        public static long allDayUtcMillis(int year, int month0, int day) {
            Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            c.clear();
            c.set(year, month0, day, 0, 0, 0);
            return c.getTimeInMillis();
        }

        /** Exclusive all-day DTEND for an inclusive last day shown in the UI. */
        public static long allDayEndExclusiveUtcMillis(int year, int month0,
                                                       int day) {
            return allDayUtcMillis(year, month0, day) + DAY_MS;
        }

        /** {year, month0, day} of an all-day UTC-midnight millis value. */
        public static int[] allDayYmd(long utcMillis) {
            Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            c.setTimeInMillis(utcMillis);
            return new int[]{c.get(Calendar.YEAR), c.get(Calendar.MONTH),
                    c.get(Calendar.DAY_OF_MONTH)};
        }

        /**
         * {year, month0, day} of the inclusive last day of an all-day event
         * whose exclusive end is endExclusiveMs (single-day when degenerate).
         */
        public static int[] allDayInclusiveEndYmd(long beginMs,
                                                 long endExclusiveMs) {
            long last = endExclusiveMs > beginMs
                    ? endExclusiveMs - DAY_MS : beginMs;
            return allDayYmd(last);
        }

        // ---- Wall-clock -> millis ----

        /**
         * Epoch millis for a date + minutes-from-midnight in a timezone.
         * minutes may be 1440 (midnight at the end of the day).
         */
        public static long wallMillis(int year, int month0, int day,
                                      int minutes, String tzId) {
            TimeZone tz = tzId == null || tzId.trim().isEmpty()
                    ? TimeZone.getDefault()
                    : TimeZone.getTimeZone(tzId.trim());
            Calendar c = Calendar.getInstance(tz);
            c.clear();
            // set(), not add(): add() counts elapsed time and lands an
            // hour off on DST change days.
            c.set(year, month0, day, minutes / 60, minutes % 60, 0);
            return c.getTimeInMillis();
        }

        // ---- RFC 5545 durations (recurring rows) ----

        /** e.g. 3600000 -> "PT1H", 90000000 -> "P1DT1H", 86400000 -> "P1D". */
        public static String formatDuration(long millis) {
            if (millis <= 0) millis = HOUR_MS;
            long totalSec = millis / 1000L;
            long days = totalSec / 86400L;
            long rem = totalSec % 86400L;
            long h = rem / 3600L;
            long m = (rem % 3600L) / 60L;
            long s = rem % 60L;
            StringBuilder sb = new StringBuilder("P");
            if (days > 0) sb.append(days).append('D');
            if (h > 0 || m > 0 || s > 0 || days == 0) {
                sb.append('T');
                if (h > 0) sb.append(h).append('H');
                if (m > 0) sb.append(m).append('M');
                if (s > 0 || (h == 0 && m == 0)) sb.append(s).append('S');
            }
            return sb.toString();
        }

        /**
         * Parse an RFC 5545 duration ("P1D", "PT1H30M", "P1DT2H", "P2W",
         * optional leading +/-). Returns -1 when unparseable/empty.
         */
        public static long parseDurationMillis(String s) {
            if (s == null) return -1;
            String t = s.trim().toUpperCase(java.util.Locale.US);
            if (t.isEmpty()) return -1;
            long sign = 1;
            if (t.startsWith("-")) { sign = -1; t = t.substring(1); }
            else if (t.startsWith("+")) { t = t.substring(1); }
            if (!t.startsWith("P")) return -1;
            t = t.substring(1);
            if (t.isEmpty()) return -1;
            try {
                long total = 0;
                boolean any = false;
                boolean inTime = false;
                int i = 0;
                while (i < t.length()) {
                    char ch = t.charAt(i);
                    if (ch == 'T') { inTime = true; i++; continue; }
                    int j = i;
                    while (j < t.length() && Character.isDigit(t.charAt(j))) j++;
                    if (j == i || j >= t.length()) return -1;
                    long n = Long.parseLong(t.substring(i, j));
                    char unit = t.charAt(j);
                    long mult;
                    if (!inTime && unit == 'W') mult = 7 * DAY_MS;
                    else if (!inTime && unit == 'D') mult = DAY_MS;
                    else if (inTime && unit == 'H') mult = HOUR_MS;
                    else if (inTime && unit == 'M') mult = 60000L;
                    else if (inTime && unit == 'S') mult = 1000L;
                    else return -1;
                    total += n * mult;
                    any = true;
                    i = j + 1;
                }
                return any ? sign * total : -1;
            } catch (Exception e) {
                return -1;
            }
        }
    }
}
