package com.stradaos.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

/**
 * Motohoras del vehículo: se acumulan con el motor en marcha si hay escáner OBD (RPM > 400),
 * o —si el escáner no está en vivo— mientras la pantalla está encendida (aprox. del tiempo con el
 * carro encendido en pantallas de auto). Se guarda en «engine_hours» (float, horas).
 */
public final class EngineHours {
    private static final float RPM_ON = 400f;
    private static final long SAVE_EVERY_MS = 60000L;

    private static long countingSince;
    private static long pendingMs;
    private static long lastSaveAt;
    private static boolean counting;

    private EngineHours() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("launcher", Context.MODE_PRIVATE);
    }

    /** Horas totales (guardadas + lo pendiente de esta sesión). */
    static float hours(SharedPreferences p) {
        return p.getFloat("engine_hours", 0f) + pendingMs / 3600000f;
    }

    static float hours(Context c) { return hours(prefs(c)); }

    /** El escáner está en vivo y el motor gira (RPM recientes > 400). */
    static boolean engineOnObd() {
        return Obd.running() && Obd.status == Obd.LIVE && Obd.RPM.has()
            && Obd.RPM.value > RPM_ON
            && SystemClock.elapsedRealtime() - Obd.RPM.at <= 5000;
    }

    /**
     * ¿Hay que contar ahora? Con OBD en vivo solo cuenta el motor; sin OBD en vivo, la pantalla
     * encendida (cuando el llamador lo indica).
     */
    static boolean shouldCount(boolean screenOn) {
        if (engineOnObd()) return true;
        if (Obd.running() && Obd.status == Obd.LIVE) return false;   // escáner vivo, motor apagado
        return screenOn;
    }

    /**
     * Actualiza el contador. Llamar con cierta frecuencia (ticker, lecturas OBD, screen on/off).
     * @param screenOn pantalla encendida según el receptor de la actividad; desde el servicio OBD
     *                 se pasa false y solo cuenta el motor.
     */
    static synchronized void tick(Context c, boolean screenOn) {
        boolean want = shouldCount(screenOn);
        long now = SystemClock.elapsedRealtime();
        if (counting) {
            long dt = now - countingSince;
            if (dt > 0 && dt < 10 * 60000L) pendingMs += dt;   // ignora saltos absurdos (pausa profunda)
            countingSince = now;
        }
        if (want) {
            if (!counting) { counting = true; countingSince = now; }
        } else {
            counting = false;
        }
        if (pendingMs >= 5000L && (pendingMs >= 60000L || now - lastSaveAt > SAVE_EVERY_MS)) {
            flush(prefs(c));
        }
    }

    /** Fuerza guardar lo pendiente (onPause, screen off, etc.). */
    static synchronized void flush(SharedPreferences p) {
        if (pendingMs <= 0) { lastSaveAt = SystemClock.elapsedRealtime(); return; }
        float add = pendingMs / 3600000f;
        pendingMs = 0;
        lastSaveAt = SystemClock.elapsedRealtime();
        p.edit().putFloat("engine_hours", p.getFloat("engine_hours", 0f) + add).apply();
    }

    static synchronized void flush(Context c) { flush(prefs(c)); }

    /** Corrige el total (p. ej. el usuario escribe el valor del tablero o de un contador). */
    static synchronized void setHours(SharedPreferences p, float h) {
        pendingMs = 0;
        counting = false;
        p.edit().putFloat("engine_hours", Math.max(0f, h)).apply();
    }

    /** Texto corto: «12,5 h» / «0,1 h». */
    static String fmt(float hours) {
        float h = hours < 0 ? 0 : hours;
        if (h < 10) return String.format(I18n.num, "%.1f", h) + " h";
        return I18n.integer(Math.round(h)) + " h";
    }

    static String fmtLeft(float left) {
        if (left <= 0) return I18n.t("¡Ya toca!");
        return fmt(left);
    }
}
