// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;

/** One instance per direct session. Match both failed local ports and actual s00 catch sites.
 * No Android status, socket, handler or attempt reference survives the session. */
final class Bind132 {
    private int ports, channels;
    private boolean progressed, scheduled;

    // Called on worker threads before s00 reports an exception or starts TCP.
    synchronized boolean result(int port, boolean success) {
        if (success) {
            boolean first=!progressed;
            progressed=true;
            return first;
        }
        switch(port) {
            case 7240: ports|=1; break;
            case 8240: ports|=2; break;
            case 9240: ports|=4; break;
            case 9241: ports|=8; break;
            case 9242: ports|=16; break;
            case 9340: ports|=32; break;
        }
        return false;
    }
    synchronized boolean failed(String name, int step) {
        if(step!=4 || progressed || scheduled || name==null) return false;
        switch(name) {
            case "Cmd": channels|=1; break;
            case "Video": channels|=2; break;
            case "Media": channels|=4; break;
            case "TTS": channels|=8; break;
            case "VR": channels|=16; break;
            case "Touch": channels|=32; break;
            default: return false;
        }
        if (!allFailed()) return false;
        scheduled=true;
        return true;
    }
    synchronized boolean portsFailed() { return !progressed && ports==63; }
    synchronized boolean allFailed() {
        return !progressed && ports==63 && channels==63;
    }
}
