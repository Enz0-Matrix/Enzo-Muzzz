package ru.enzo.muzzz;

interface IShell {
    void destroy() = 16777114;
    String sh(String cmd) = 1;
    /** Sends all audio of these uids to one output device. Returns "OK" or the error text. */
    String route(in int[] uids, int deviceId) = 2;
    void unroute() = 3;
}
