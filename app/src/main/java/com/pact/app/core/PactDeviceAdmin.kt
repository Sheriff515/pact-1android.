package com.pact.app.core

import android.app.admin.DeviceAdminReceiver

/**
 * Optional "uninstall protection": while PACT is an active device administrator, Android makes the
 * user deactivate it (a deliberate extra step) before PACT can be uninstalled.
 * It requests no policies and gives PACT no control over the device.
 */
class PactDeviceAdmin : DeviceAdminReceiver()
