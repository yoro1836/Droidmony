package moe.n4tsu.ash;
import android.content.*; import android.net.*; import android.net.wifi.*; import android.os.Bundle; import android.os.SystemClock; import android.telephony.*;
import droidmony.WifiScan;
import java.io.*; import java.net.*; import java.util.*; import java.util.concurrent.*;
/** What Android knows about the connection, for HarmonyOS: run/net (addresses and kind of connection, read by runtime/net.cc), /dev/msh/wifi, /dev/msh/wifi_scan (read by drivers/wifi) and /dev/msh/sim. */
@SuppressWarnings({"deprecation", "unchecked"})
class Net {
  final File run, out; final Context c; final ConnectivityManager cm; final WifiManager wm;
  ConnectivityManager.NetworkCallback cb, wifiCb;
  BroadcastReceiver scanReceiver;
  volatile boolean closed;
  LinkProperties lp; volatile NetworkCapabilities nc, wifiNc;
  String wifi = null; final boolean pc; volatile droidmony.Settings conf;
  volatile String justLostSsid = ""; volatile long justLostAt;
  volatile CountDownLatch activeScan;
  final ExecutorService scanBg = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "msh-wifi-scan-bg"); t.setDaemon(true); return t; });

  Net(Context c, File run, File out, boolean pc, droidmony.Settings conf) {
    this.pc = pc; this.conf = conf; this.c = c; this.run = run; this.out = out; out.mkdirs();
    cm = c.getSystemService(ConnectivityManager.class);
    wm = c.getSystemService(WifiManager.class);
    try { android.net.Network n = cm.getActiveNetwork(); lp = cm.getLinkProperties(n); nc = cm.getNetworkCapabilities(n); save(); } catch (Exception e) { android.util.Log.w("msh", "network", e); }
    cb = Build() ? new CB(ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) : new CB(0);
    cm.registerDefaultNetworkCallback(cb);
    wifiCb = Build() ? new WifiCB(ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) : new WifiCB(0);
    try { cm.registerNetworkCallback(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), wifiCb); } catch (Exception e) { android.util.Log.w("msh", "wifi callback", e); wifiCb = null; }
    scanReceiver = new BroadcastReceiver() {
      @Override public void onReceive(Context ctx, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (WifiManager.WIFI_STATE_CHANGED_ACTION.equals(action)) {
          int state = intent.getIntExtra(WifiManager.EXTRA_WIFI_STATE, WifiManager.WIFI_STATE_UNKNOWN);
          if (state == WifiManager.WIFI_STATE_ENABLED) {
            lastScanRefreshAt = 0L;
            refreshScanCacheAsync();
          } else if (state == WifiManager.WIFI_STATE_DISABLED) {
            hasScanData = false;
            write(out, "wifi_scan", "");
          }
          return;
        }
        CountDownLatch l = activeScan;
        if (l != null) l.countDown();
        else refreshScanCacheAsync();
      }
    };
    try {
      IntentFilter f = new IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION);
      f.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
      if (android.os.Build.VERSION.SDK_INT >= 33) c.registerReceiver(scanReceiver, f, Context.RECEIVER_EXPORTED);
      else c.registerReceiver(scanReceiver, f);
    } catch (Exception e) { android.util.Log.w("msh", "scan receiver", e); scanReceiver = null; }
    try { first.await(1500, TimeUnit.MILLISECONDS); } catch (InterruptedException e) { }
  } // only the callback is told the network's name

  void close() {
    closed = true;
    CountDownLatch l = activeScan;
    if (l != null) l.countDown();
    try { if (cb != null) cm.unregisterNetworkCallback(cb); } catch (Exception e) { }
    try { if (wifiCb != null) cm.unregisterNetworkCallback(wifiCb); } catch (Exception e) { }
    try { if (scanReceiver != null) c.unregisterReceiver(scanReceiver); } catch (Exception e) { }
    scanBg.shutdownNow();
  }

  static final String UNKNOWN = "Android Wi-Fi"; final CountDownLatch first = new CountDownLatch(1);
  static boolean Build() { return android.os.Build.VERSION.SDK_INT >= 31; }
  class CB extends ConnectivityManager.NetworkCallback { CB(int f) { super(f); }
    public void onLinkPropertiesChanged(android.net.Network n, LinkProperties p) { lp = p; save(); }
    public void onCapabilitiesChanged(android.net.Network n, NetworkCapabilities p) { nc = p; save(); first.countDown(); }
    public void onLost(android.net.Network n) { lp = null; nc = null; save(); } }
  class WifiCB extends ConnectivityManager.NetworkCallback { WifiCB(int f) { super(f); }
    public void onCapabilitiesChanged(android.net.Network n, NetworkCapabilities p) { wifiNc = p; save(); first.countDown(); }
    public void onLost(android.net.Network n) {
      String prev = ssid;
      wifiNc = null;
      if (prev != null && !prev.isEmpty() && !prev.equals(UNKNOWN)) { justLostSsid = prev; justLostAt = SystemClock.elapsedRealtime(); }
      save();
    } }

  static long num(InetAddress a) { byte[] b = a.getAddress(); return (b[0] & 255L) | (b[1] & 255L) << 8 | (b[2] & 255L) << 16 | (b[3] & 255L) << 24; }
  static void write(File d, String n, String s) { try { File t = new File(d, n + ".new"); Main.put(t, s); t.renameTo(new File(d, n)); } catch (IOException e) { } }
  InetAddress ip, gw, dns; int prefix;
  void modem() { String b = android.os.Build.getRadioVersion(); write(out, "modem", droidmony.Identity.INSTANCE.modem(conf, b == null || b.isEmpty() ? "unknown" : b)); }
  synchronized void save() { ip = gw = dns = null; prefix = 24; try { if (lp != null) { for (LinkAddress a : lp.getLinkAddresses()) if (a.getAddress() instanceof Inet4Address && ip == null) { ip = a.getAddress(); prefix = a.getPrefixLength(); } for (RouteInfo r : lp.getRoutes()) if (r.isDefaultRoute() && r.getGateway() instanceof Inet4Address && !r.getGateway().isAnyLocalAddress()) gw = r.getGateway(); for (InetAddress d : lp.getDnsServers()) if (d instanceof Inet4Address && dns == null) dns = d; }
      // a mobile network without IPv4, or without a gateway: HarmonyOS only needs something to show, the data takes Android's way
      if (ip == null) ip = InetAddress.getByAddress(new byte[]{(byte) 192, 0, 0, 2}); if (gw == null) gw = InetAddress.getByAddress(new byte[]{(byte) 192, 0, 0, 1}); if (dns == null) dns = InetAddress.getByAddress(new byte[]{8, 8, 8, 8}); } catch (UnknownHostException e) { return; }
    radio(); NetworkCapabilities active = nc;
    String t = num(ip) + " " + prefix + " " + num(gw) + " " + num(dns) + " " + (active == null && wifiNc == null ? 0 : droidmony.Link.INSTANCE.mode(conf, wifi != null && !wifi.isEmpty() ? 2 : !pc && active != null && active.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? 3 : 1 /* the PC version has no place for a card: mobile data is a cable there */)) + "\n"; if (!t.equals(last)) { last = t; write(run, "net", t); write(out, "net", t); } }
  String last = "", ssid = "", bssid = ""; int lock;
  final long[][] sum = new long[3][4]; long[] was;
  /** What this app, so all of HarmonyOS, has sent and received, on the interface HarmonyOS sees (2 cable, 3 Wi-Fi, 4 mobile: Main.cable): for runtime/net.cc and /sys. */
  void traffic() { int me = android.os.Process.myUid(); long[] now = {TrafficStats.getUidRxPackets(me), TrafficStats.getUidRxBytes(me), TrafficStats.getUidTxPackets(me), TrafficStats.getUidTxBytes(me)}; int i = last.endsWith(" 2\n") ? 1 : last.endsWith(" 3\n") ? 2 : 0; boolean moved = was == null; if (was != null) for (int k = 0; k < 4; k++) if (now[k] > was[k]) { sum[i][k] += now[k] - was[k]; moved = true; } was = now; if (!moved) return;
    StringBuilder t = new StringBuilder(); for (int k = 0; k < 3; k++) t.append(k + 2).append(' ').append(sum[k][0]).append(' ').append(sum[k][1]).append(' ').append(sum[k][2]).append(' ').append(sum[k][3]).append('\n'); Main.over(out, "traffic", t.toString());
    File d = new File(out.getParentFile().getParentFile(), "sys/class/net/" + new String[]{"eth0", "wlan0", "rmnet0"}[i] + "/statistics"); String[] n = {"rx_packets", "rx_bytes", "tx_packets", "tx_bytes"}; for (int k = 0; k < 4; k++) Main.over(d, n[k], sum[i][k] + "\n"); }

  private boolean hasLocation() {
    return c.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED;
  }

  private boolean isHostWifiEnabled() {
    try { if (wm != null) return wm.isWifiEnabled(); } catch (Throwable t) { }
    if (ShizukuBridge.isReady()) {
      Boolean on = ShizukuBridge.INSTANCE.withService(svc -> {
        try { return svc.isWifiEnabled(); } catch (Throwable t) { return null; }
      });
      if (on != null) return on;
    }
    return false;
  }

  volatile long lastScanRefreshAt;
  volatile long lastBgScanStartAt;
  volatile boolean hasScanData;

  /** A VPN can report TRANSPORT_WIFI with VpnTransportInfo. The Wi-Fi callback still has the access point. */
  private NetworkCapabilities wifiCapabilities() {
    NetworkCapabilities active = nc, observed = wifiNc;
    if (active == null || !active.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return observed;
    return observed != null && !(active.getTransportInfo() instanceof WifiInfo) ? observed : active;
  }

  /** Called now and then: strength changes without a call. */
  synchronized void radio() {
    StringBuilder w = new StringBuilder();
    NetworkCapabilities wnc = wifiCapabilities();
    WifiInfo i = wnc != null && wnc.getTransportInfo() instanceof WifiInfo x ? x : null;
    if (i != null) {
      String s = i.getSSID();
      String unquoted = s != null && s.startsWith("\"") && s.endsWith("\"") && s.length() > 2 ? s.substring(1, s.length() - 1).replace('\n', ' ') : "";
      boolean known = !unquoted.isEmpty() && !"<unknown ssid>".equalsIgnoreCase(unquoted);
      ssid = known ? unquoted : UNKNOWN;
      bssid = i.getBSSID() == null ? "02:00:00:00:00:00" : i.getBSSID();
      lock = i.getCurrentSecurityType();
      int l = wnc.getSignalStrength();
      int rssi = l == NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED ? i.getRssi() : l;
      if (!known && ShizukuBridge.isReady()) {
        String priv = ShizukuBridge.INSTANCE.withService(svc -> {
          try { return svc.getConnectedWifi(); } catch (Throwable t) { return ""; }
        });
        if (priv != null && !priv.isEmpty()) {
          w.append(priv);
          for (String line : priv.split("\n")) {
            if (line.startsWith("ssid=")) ssid = line.substring(5);
            else if (line.startsWith("bssid=")) bssid = line.substring(6);
            else if (line.startsWith("security=")) try { lock = Integer.parseInt(line.substring(9)); } catch (NumberFormatException e) { }
          }
        }
      }
      if (w.length() == 0 && key() != null) {
        w.append("ssid=").append(ssid).append("\nbssid=").append(bssid).append("\nrssi=").append(rssi).append("\nfreq=").append(i.getFrequency()).append("\nspeed=").append(i.getLinkSpeed()).append("\nsecurity=").append(lock).append("\nstandard=").append(i.getWifiStandard()).append('\n');
      }
    } else if (wnc != null && ShizukuBridge.isReady()) {
      String priv = ShizukuBridge.INSTANCE.withService(svc -> {
        try { return svc.getConnectedWifi(); } catch (Throwable t) { return ""; }
      });
      if (priv != null && !priv.isEmpty()) {
        w.append(priv);
        for (String line : priv.split("\n")) {
          if (line.startsWith("ssid=")) ssid = line.substring(5);
          else if (line.startsWith("bssid=")) bssid = line.substring(6);
          else if (line.startsWith("security=")) try { lock = Integer.parseInt(line.substring(9)); } catch (NumberFormatException e) { }
        }
      }
    } // a kind of login HarmonyOS could not show stays a cable
    if (w.length() == 0 && !isHostWifiEnabled()) {
      hasScanData = false;
      write(out, "wifi_scan", "");
    } else if (!hasScanData && ShizukuBridge.isReady() && SystemClock.elapsedRealtime() - lastScanRefreshAt > 10_000L) {
      lastScanRefreshAt = SystemClock.elapsedRealtime();
      refreshScanCacheAsync();
    }
    String told = droidmony.Link.INSTANCE.wifi(conf, w.toString()); // the user can have HarmonyOS see another network than Android's
    for (String l : told.split("\n")) if (l.startsWith("ssid=")) ssid = l.substring(5); else if (l.startsWith("bssid=")) bssid = l.substring(6); else if (l.startsWith("security=")) try { lock = Integer.parseInt(l.substring(9)); } catch (NumberFormatException e) { }
    if (!told.equals(wifi) || !new File(out, "wifi").exists()) { wifi = told; write(out, "wifi", wifi); }
    for (int k = 0; k < 2; k++) { String m = droidmony.Link.INSTANCE.sim(conf, k, card(k)); if (!m.equals(sims[k])) { sims[k] = m; write(out, k == 0 ? "sim" : "sim1", m); } }
  }

  private List<WifiScan.Ap> convertScanResults(List<ScanResult> list) {
    List<WifiScan.Ap> aps = new ArrayList<>(list.size());
    for (ScanResult sr : list) {
      if (sr == null || sr.BSSID == null || sr.frequency <= 0) continue;
      String name = sr.SSID == null ? "" : sr.SSID;
      if (name.isEmpty()) continue;
      int sec = WifiScan.INSTANCE.secFromFlags(sr.capabilities == null ? "" : sr.capabilities);
      int std = 0;
      try { std = sr.getWifiStandard(); } catch (Throwable t) { }
      aps.add(new WifiScan.Ap(name, sr.BSSID, sr.frequency, sr.level, sec, std));
    }
    return aps;
  }

  private List<WifiScan.Ap> collectScanAps() {
    if (ShizukuBridge.isReady()) {
      Bundle b = ShizukuBridge.INSTANCE.withService(svc -> {
        try { return svc.getWifiScanResults(); } catch (Throwable t) { return null; }
      });
      if (b != null) {
        try {
          b.setClassLoader(ScanResult.class.getClassLoader());
          ArrayList<ScanResult> list = b.getParcelableArrayList("list");
          if (list != null && !list.isEmpty()) return convertScanResults(list);
        } catch (Throwable t) { android.util.Log.w("msh", "scan bundle", t); }
        String cmd = b.getString("cmd");
        if (cmd != null && !cmd.isEmpty()) return WifiScan.INSTANCE.parseCmdScanResults(cmd);
      }
    }
    if (hasLocation() && wm != null) {
      try {
        List<ScanResult> list = wm.getScanResults();
        if (list != null && !list.isEmpty()) return convertScanResults(list);
      } catch (Throwable t) { android.util.Log.w("msh", "local getScanResults", t); }
    }
    return Collections.emptyList();
  }

  void refreshScanCacheAsync() {
    if (closed) return;
    try { scanBg.execute(this::refreshScanCache); } catch (RejectedExecutionException e) { }
  }

  void refreshScanCache() {
    if (closed) return;
    if (!isHostWifiEnabled()) { hasScanData = false; write(out, "wifi_scan", ""); return; }
    List<WifiScan.Ap> aps = collectScanAps();
    if (aps.isEmpty() && ShizukuBridge.isReady() && SystemClock.elapsedRealtime() - lastBgScanStartAt > 5_000L) {
      lastBgScanStartAt = SystemClock.elapsedRealtime();
      Boolean started = ShizukuBridge.INSTANCE.withService(svc -> {
        try { return svc.startWifiScan(); } catch (Throwable t) { return false; }
      });
      if (Boolean.TRUE.equals(started)) {
        SystemClock.sleep(1200);
        if (closed) return;
        aps = collectScanAps();
      }
    }
    String text = WifiScan.INSTANCE.formatScan(aps, WifiScan.MAX_APS);
    hasScanData = !text.isEmpty();
    write(out, "wifi_scan", text);
    android.util.Log.i("msh", "wifi scan cache: " + aps.size() + " aps (shizuku=" + ShizukuBridge.isReady() + ")");
  }

  private String currentConnectedSsid() {
    NetworkCapabilities wnc = wifiCapabilities();
    if (wnc != null && wnc.getTransportInfo() instanceof WifiInfo x) {
      String s = x.getSSID();
      if (s != null && s.startsWith("\"") && s.length() > 2) return s.substring(1, s.length() - 1).replace('\n', ' ');
    }
    if (ShizukuBridge.isReady()) {
      String priv = ShizukuBridge.INSTANCE.withService(svc -> {
        try { return svc.getConnectedWifi(); } catch (Throwable t) { return ""; }
      });
      if (priv != null) {
        for (String line : priv.split("\n")) {
          if (line.startsWith("ssid=")) return line.substring(5);
        }
      }
    }
    return "";
  }

  /** Handles synchronous D_WIFI commands from drivers/wifi via Main.wifiNext/wifiDone. */
  int handleWifiCmd(int op, int sec, String targetSsid, String targetBssid, String psk) {
    if (op == 1) { // WIFI_OP_SCAN
      if (!isHostWifiEnabled()) { hasScanData = false; write(out, "wifi_scan", ""); return 0; }
      boolean shizuku = ShizukuBridge.isReady();
      if (!shizuku && !hasLocation()) return -2;
      CountDownLatch latch = new CountDownLatch(1);
      activeScan = latch;
      boolean started = false;
      try {
        if (shizuku) {
          Boolean r = ShizukuBridge.INSTANCE.withService(svc -> {
            try { return svc.startWifiScan(); } catch (Throwable t) { return false; }
          });
          started = Boolean.TRUE.equals(r);
        } else if (wm != null) {
          try { started = wm.startScan(); } catch (Throwable t) { }
        }
        if (started) try { latch.await(1500, TimeUnit.MILLISECONDS); } catch (InterruptedException e) { }
      } finally {
        if (activeScan == latch) activeScan = null;
      }
      List<WifiScan.Ap> aps = collectScanAps();
      String text = WifiScan.INSTANCE.formatScan(aps, WifiScan.MAX_APS);
      hasScanData = !text.isEmpty();
      write(out, "wifi_scan", text);
      android.util.Log.i("msh", "wifi scan op: " + aps.size() + " aps (shizuku=" + shizuku + ", started=" + started + ")");
      return 0;
    }
    if (op == 2) { // WIFI_OP_CONNECT
      if (targetSsid == null || targetSsid.isEmpty() || !isHostWifiEnabled()) return -1;
      if (targetSsid.equals(currentConnectedSsid())) { save(); return 0; }
      if (!ShizukuBridge.isReady()) return -2;
      String safePsk = psk == null ? "" : psk;
      if (WifiScan.INSTANCE.isPlaceholderSecret(safePsk)
          && targetSsid.equals(justLostSsid)
          && SystemClock.elapsedRealtime() - justLostAt < 15_000L) {
        return -1;
      }
      String safeBssid = targetBssid == null ? "" : targetBssid;
      Integer res = ShizukuBridge.INSTANCE.withService(svc -> {
        try {
          if (sec == 0 || sec == 6) {
            int saved = svc.connectSavedWifi(targetSsid, safeBssid);
            return saved == 0 ? 0 : svc.connectWifi(targetSsid, safeBssid, sec, "");
          }
          if (safePsk.isEmpty() || WifiScan.INSTANCE.isPlaceholderSecret(safePsk)) {
            return svc.connectSavedWifi(targetSsid, safeBssid);
          }
          return svc.connectWifi(targetSsid, safeBssid, sec, safePsk);
        } catch (Throwable t) {
          android.util.Log.w("msh", "connectWifi", t);
          return -1;
        }
      });
      if (res == null || res < 0) return -1;
      justLostSsid = ""; justLostAt = 0L;
      long deadline = SystemClock.elapsedRealtime() + 10_000L;
      while (!closed && SystemClock.elapsedRealtime() < deadline) {
        if (targetSsid.equals(currentConnectedSsid())) { radio(); save(); return 0; }
        SystemClock.sleep(200);
      }
      return -1;
    }
    return -1;
  }

  final String[] sims = new String[2];
  /** What Android says about the card in this place; needs no permission beyond the one for the kind of network. */
  String card(int slot) { StringBuilder m = new StringBuilder(); try { TelephonyManager t = c.getSystemService(TelephonyManager.class); int state = t.getSimState(slot), id = -1; if (android.os.Build.VERSION.SDK_INT >= 34) id = SubscriptionManager.getSubscriptionId(slot); else { int[] a = c.getSystemService(SubscriptionManager.class).getSubscriptionIds(slot); if (a != null && a.length > 0) id = a[0]; } if (id < 0) return "state=" + (state == TelephonyManager.SIM_STATE_READY ? 1 : state) + "\n"; t = t.createForSubscriptionId(id);
    m.append("state=").append(state).append("\nsim=").append(t.getSimOperator()).append("\nsimname=").append(t.getSimOperatorName()).append("\ncountry=").append(t.getSimCountryIso()).append("\nnet=").append(t.getNetworkOperator()).append("\nnetname=").append(t.getNetworkOperatorName()).append("\nroaming=").append(t.isNetworkRoaming()).append('\n'); SignalStrength s = t.getSignalStrength(); if (s != null) m.append("level=").append(s.getLevel()).append('\n'); m.append("data=").append(id == SubscriptionManager.getDefaultDataSubscriptionId() ? 1 : 0).append("\ntype=").append(t.getDataNetworkType()).append("\nzone=").append(java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 1000).append('\n'); } catch (Exception e) { android.util.Log.w("msh", "card " + slot, e); } return m.toString(); }
  /** The kind of login in HarmonyOS' words. */
  String key() { return switch (lock) { case 0 -> "NONE"; case 2 -> "WPA-PSK"; case 4 -> "SAE"; case 6 -> "OWE"; default -> null; }; }
  static String hex(String s) { StringBuilder h = new StringBuilder(); for (byte b : s.getBytes(java.nio.charset.StandardCharsets.UTF_8)) h.append(String.format("%02x", b)); return h.toString(); }
  /** Makes HarmonyOS know the network Android is on, as if someone had typed its password there, so that it joins by itself. The password written here is a made-up one: Android does not tell the real one, and drivers/wifi needs none. */
  synchronized void known(File f) throws IOException { if (wifi == null || wifi.isEmpty()) return; f.getParentFile().mkdirs(); /* new data: init finds the folder there */ String h = hex(ssid); String old = f.exists() ? new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8) : ""; if (old.toLowerCase().contains("hexssid=" + h + "\n")) return; if (!ssid.equals(UNKNOWN)) old = old.replaceAll("(?s)\\[WifiDeviceConfig_\\d+\\] \\{(?:(?!\\n\\}).)*?HexSsid=" + hex(UNKNOWN) + "\\n.*?\\n\\}\\n", ""); int n = old.split("\\[WifiDeviceConfig_", -1).length;
    String k = key(), e = "    "; boolean open = k.equals("NONE") || k.equals("OWE"); Main.put(f, old + "[WifiDeviceConfig_" + n + "] {\n" + e + "<WifiDeviceConfig>\n" + e + "version=-1\n" + e + "instanceId=0\n" + e + "uid=1000\n" + e + "bssid=" + bssid + "\n" + e + "userSelectBssid=\n" + e + "ssid=" + ssid.replaceAll("[;#]", "_") + "\n" + e + "HexSsid=" + h + "\n" + e + "hiddenSSID=0\n" + e + "keyMgmt=" + k + "\n" + e + "isAllowAutoConnect=1\n" + e + "preSharedKey=" + (open ? "" : "msh-no-password") + "\n" + e + "wepTxKeyIndex=0\n" + e + "</WifiDeviceConfig>\n\n}\n"); }
}
