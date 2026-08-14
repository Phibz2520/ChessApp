package com.example.chess;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.google.android.gms.nearby.Nearby;
import com.google.android.gms.nearby.connection.AdvertisingOptions;
import com.google.android.gms.nearby.connection.ConnectionInfo;
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback;
import com.google.android.gms.nearby.connection.ConnectionResolution;
import com.google.android.gms.nearby.connection.ConnectionsClient;
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes;
import com.google.android.gms.nearby.connection.DiscoveryOptions;
import com.google.android.gms.nearby.connection.Payload;
import com.google.android.gms.nearby.connection.PayloadCallback;
import com.google.android.gms.nearby.connection.PayloadTransferUpdate;
import com.google.android.gms.nearby.connection.Strategy;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;


public class NearbyActivity extends Activity {
 private static final String TAG = "NearbyActivity";
 private static final String SERVICE_ID = "com.example.chess.SERVICE_ID";
 private static final int RC_PERMISSIONS = 1001;
    private ConnectionsClient connectionsClient;
private TextView logView;
private EditText moveInput;
private final Set<String> connectedEndpoints = new HashSet<>();
private String lastEndpoint = null;

@Override
protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    connectionsClient = Nearby.getConnectionsClient(this);

    // simple UI
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    Button btnAdvertise = new Button(this); btnAdvertise.setText("Advertise (Host)");
    Button btnDiscover = new Button(this); btnDiscover.setText("Discover (Join)");
    Button btnStop = new Button(this); btnStop.setText("Stop All");
    moveInput = new EditText(this); moveInput.setHint("{\"type\":\"move\",\"from\":\"e2\",\"to\":\"e4\"}");
    Button btnSend = new Button(this); btnSend.setText("Send Move");
    logView = new TextView(this);
    ScrollView scroll = new ScrollView(this); scroll.addView(logView);

    root.addView(btnAdvertise);
    root.addView(btnDiscover);
    root.addView(btnStop);
    root.addView(moveInput);
    root.addView(btnSend);
    root.addView(scroll);

    setContentView(root);

    btnAdvertise.setOnClickListener(v -> {
        if (checkPermissions()) startAdvertising();
    });

    btnDiscover.setOnClickListener(v -> {
        if (checkPermissions()) startDiscovery();
    });

    btnStop.setOnClickListener(v -> {
        connectionsClient.stopAllEndpoints();
        connectionsClient.stopAdvertising();
        connectionsClient.stopDiscovery();
        log("Stopped advertising/discovery and disconnected.");
        connectedEndpoints.clear();
        lastEndpoint = null;
    });

    btnSend.setOnClickListener(v -> {
        String json = moveInput.getText().toString().trim();
        if (json.isEmpty()) return;
        if (lastEndpoint == null && connectedEndpoints.isEmpty()) {
            log("No connected endpoint to send to.");
            return;
        }
        // broadcast to all connected endpoints
        for (String endpointId : connectedEndpoints) {
            Payload p = Payload.fromBytes(json.getBytes(StandardCharsets.UTF_8));
            connectionsClient.sendPayload(endpointId, p);
            log("Sent to " + endpointId + ": " + json);
        }
    });
}

private boolean checkPermissions() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        String[] perms = new String[] {
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
        };
        return requestMissing(perms);
    } else {
        String[] perms = new String[] {
                Manifest.permission.ACCESS_FINE_LOCATION
        };
        return requestMissing(perms);
    }
}

private boolean requestMissing(String[] perms) {
    boolean need = false;
    for (String p : perms) {
        if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
            need = true;
        }
    }
    if (need) {
        ActivityCompat.requestPermissions(this, perms, RC_PERMISSIONS);
        return false;
    }
    return true;
}

private void startAdvertising() {
    AdvertisingOptions options = new AdvertisingOptions.Builder().setStrategy(Strategy.P2P_STAR).build();
    connectionsClient.startAdvertising(
            /* endpointName= */ Build.MODEL,
            SERVICE_ID,
            connectionLifecycleCallback,
            options
    ).addOnSuccessListener(aVoid -> log("Advertising started"))
     .addOnFailureListener(e -> log("Advertising failed: " + e.getMessage()));
}

private void startDiscovery() {
    DiscoveryOptions options = new DiscoveryOptions.Builder().setStrategy(Strategy.P2P_STAR).build();
    connectionsClient.startDiscovery(
            SERVICE_ID,
            endpointDiscoveryCallback,
            options
    ).addOnSuccessListener(aVoid -> log("Discovery started"))
     .addOnFailureListener(e -> log("Discovery failed: " + e.getMessage()));
}

private final com.google.android.gms.nearby.connection.EndpointDiscoveryCallback endpointDiscoveryCallback =
        new com.google.android.gms.nearby.connection.EndpointDiscoveryCallback() {
            @Override
            public void onEndpointFound(@NonNull String endpointId, @NonNull com.google.android.gms.nearby.connection.DiscoveredEndpointInfo info) {
                log("Found endpoint: " + endpointId + " name=" + info.getEndpointName());
                // request connection immediately for demo; in production show a UI prompt
                connectionsClient.requestConnection(Build.MODEL, endpointId, connectionLifecycleCallback)
                        .addOnSuccessListener(aVoid -> log("Requested connection to " + endpointId))
                        .addOnFailureListener(e -> log("Request connection failed: " + e.getMessage()));
            }

            @Override
            public void onEndpointLost(@NonNull String endpointId) {
                log("Endpoint lost: " + endpointId);
            }
        };

private final ConnectionLifecycleCallback connectionLifecycleCallback = new ConnectionLifecycleCallback() {
    @Override
    public void onConnectionInitiated(@NonNull String endpointId, @NonNull ConnectionInfo connectionInfo) {
        log("Connection initiated from " + endpointId + " name=" + connectionInfo.getEndpointName());
        // Automatically accept the connection for demo. In production ask the user.
        connectionsClient.acceptConnection(endpointId, payloadCallback)
                .addOnSuccessListener(aVoid -> log("Accepted connection: " + endpointId))
                .addOnFailureListener(e -> log("Accept failed: " + e.getMessage()));
    }

    @Override
    public void onConnectionResult(@NonNull String endpointId, @NonNull ConnectionResolution result) {
        if (result.getStatus().getStatusCode() == ConnectionsStatusCodes.STATUS_OK) {
            log("Connected: " + endpointId);
            connectedEndpoints.add(endpointId);
            lastEndpoint = endpointId;
        } else {
            log("Connection failed to " + endpointId + " : " + result.getStatus().getStatusMessage());
        }
    }

    @Override
    public void onDisconnected(@NonNull String endpointId) {
        log("Disconnected: " + endpointId);
        connectedEndpoints.remove(endpointId);
        if (endpointId.equals(lastEndpoint)) lastEndpoint = null;
    }
};

private final PayloadCallback payloadCallback = new PayloadCallback() {
    @Override
    public void onPayloadReceived(@NonNull String endpointId, @NonNull Payload payload) {
        if (payload.getType() == Payload.Type.BYTES) {
            String msg = new String(payload.asBytes(), StandardCharsets.UTF_8);
            log("Received from " + endpointId + ": " + msg);
            // Optionally parse JSON here and apply move to board
        } else {
            log("Received non-bytes payload from " + endpointId);
        }
    }

    @Override
    public void onPayloadTransferUpdate(@NonNull String endpointId, @NonNull PayloadTransferUpdate update) {
        // not used for BYTES, but can track progress for FILEs
    }
};

private void log(String s) {
    Log.i(TAG, s);
    runOnUiThread(() -> {
        logView.append(s + "\n");
    });
}

// permission result
@Override
public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
    if (requestCode == RC_PERMISSIONS) {
        boolean ok = true;
        for (int r : grantResults) if (r != PackageManager.PERMISSION_GRANTED) ok = false;
        if (ok) log("Permissions granted. Try Advertise or Discover again.");
        else log("Permissions denied.");
    } else {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }
}

}