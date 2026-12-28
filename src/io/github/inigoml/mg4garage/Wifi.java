package io.github.inigoml.mg4garage;

import android.content.Context;
import android.net.wifi.SupplicantState;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

final class Wifi {
    private Wifi() {}

    /**
     * Name of the Wi-Fi the car is connected to, or null if there is none or Android will not say.
     * Android 9 only gives it with location permission and the car's location switched on.
     */
    static String current(Context c) {
        try {
            WifiManager w = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            WifiInfo i = w == null ? null : w.getConnectionInfo();
            if (i == null || i.getSupplicantState() != SupplicantState.COMPLETED) return null;
            return Rules.wifiName(i.getSSID());
        } catch (RuntimeException e) {
            return null; // the maker blocks it: carry on with the GPS
        }
    }
}
