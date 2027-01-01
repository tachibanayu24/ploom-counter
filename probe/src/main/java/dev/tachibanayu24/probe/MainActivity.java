package dev.tachibanayu24.probe;

import android.app.Activity;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.os.*;
import android.util.Log;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String,BluetoothDevice> devices = new LinkedHashMap<>();
    private final List<String> rows = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private TextView status;
    private boolean scanning;
    private final String[] permissions = {"android.permission.BLUETOOTH_SCAN","android.permission.BLUETOOTH_CONNECT"};

    private void report(String msg) {
        Log.i("PloomProbe",msg);
        status.setText(msg);
    }

    private void button(LinearLayout parent,String label,Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(v -> action.run());
        parent.addView(b);
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(36,110,36,80);
        status = new TextView(this);
        status.setTextSize(18);
        root.addView(status);
        button(root,"検索",this::scan);
        button(root,"状態を読み取る",this::snapshot);
        button(root,"切断",this::close);
        ListView list = new ListView(this);
        adapter = new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,rows);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p,v,i,id)->{
            BluetoothDevice d = new ArrayList<>(devices.values()).get(i);
            close();
            report("接続中");
            gatt=d.connectGatt(this,false,callback,BluetoothDevice.TRANSPORT_LE);
        });
        root.addView(list);
        setContentView(root);
        scan();
    }

    private void scan() {
        for(String p:permissions) if(checkSelfPermission(p)!=0) {
            requestPermissions(permissions,1);
            return;
        }
        close();
        BluetoothAdapter bt=getSystemService(BluetoothManager.class).getAdapter();
        if(bt==null || (scanner=bt.getBluetoothLeScanner())==null) {
            report("Bluetoothをオンにしてください");
            return;
        }
        devices.clear();
        rows.clear();
        for(BluetoothDevice d:bt.getBondedDevices())
            if(d.getType()!=BluetoothDevice.DEVICE_TYPE_CLASSIC) add(d,"登録済み");
        adapter.notifyDataSetChanged();
        scanning=true;
        scanner.startScan(null,new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),scanCallback);
        report("Ploomを選択してください");
        ui.postDelayed(stop,60000);
    }

    @Override public void onRequestPermissionsResult(int code,String[] p,int[] results) {
        if(results.length==2 && results[0]==0 && results[1]==0) scan();
        else report("検索には付近のデバイスの権限が必要です");
    }

    private void add(BluetoothDevice d,String detail) {
        String key=d.getAddress();
        if(devices.containsKey(key)) return;
        devices.put(key,d);
        String name=d.getName();
        rows.add((name==null?"名称なし":name)+"  "+key.substring(12)+"  "+detail);
        adapter.notifyDataSetChanged();
    }

    private final ScanCallback scanCallback=new ScanCallback() {
        @Override public void onScanResult(int type,ScanResult r) {
            if(!scanning || !r.isConnectable()) return;
            BluetoothDevice d=r.getDevice();
            add(d,r.getRssi()+" dBm");
        }
        @Override public void onScanFailed(int error) { report("検索エラー "+error); }
    };

    private final Runnable stop=()->{
        if(scanning) scanner.stopScan(scanCallback);
        scanning=false;
    };
    private final Queue<BluetoothGattCharacteristic> queue=new ArrayDeque<>();
    private BluetoothGattCharacteristic current;
    private int count;
    private boolean ready;

    private void close() {
        ui.removeCallbacks(stop);
        stop.run();
        ready=false;
        queue.clear();
        current=null;
        BluetoothGatt old=gatt;
        gatt=null;
        if(old!=null) old.close();
        report("未接続");
    }

    private void snapshot() {
        if(!ready || current!=null) return;
        count=0;
        report("読み取り中");
        for(BluetoothGattService s:gatt.getServices()) {
            for(BluetoothGattCharacteristic c:s.getCharacteristics()) {
                String id=c.getUuid().toString();
                Log.i("PloomProbe",s.getUuid()+" "+id+" properties="+c.getProperties());
                if((c.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ)!=0 &&
                   !id.startsWith("00002a00-") && !id.startsWith("00002a25-") &&
                   !id.startsWith("00002a23-")) queue.add(c);
            }
        }
        next();
    }

    private void next() {
        while((current=queue.poll())!=null) {
            if(gatt.readCharacteristic(current)) return;
            Log.i("PloomProbe","skip "+current.getUuid());
        }
        report("読み取り完了 "+count+" 件");
    }

    private final BluetoothGattCallback callback=new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g,int result,int state) {
            ui.post(()->{
                if(g!=gatt) return;
                if(result==0 && state==BluetoothProfile.STATE_CONNECTED && g.discoverServices())
                    report("サービスを確認中");
                else {
                    close();
                    report("接続終了 "+result);
                }
            });
        }
        @Override public void onServicesDiscovered(BluetoothGatt g,int result) {
            ui.post(()->{
                if(g!=gatt) return;
                if(result!=0) { report("サービス取得エラー "+result); return; }
                ready=true;
                snapshot();
            });
        }
        @Override public void onCharacteristicRead(BluetoothGatt g,BluetoothGattCharacteristic c,int result) {
            byte[] bytes=c.getValue();
            StringBuilder value=new StringBuilder();
            if(result==0 && bytes!=null) for(byte b:bytes) value.append(String.format("%02x",b));
            ui.post(()->{
                if(g!=gatt || c!=current) return;
                if(result==0) count++;
                Log.i("PloomProbe","read "+c.getUuid()+" status="+result+" bytes="+value.length()/2);
                next();
            });
        }
    };

    @Override protected void onDestroy() {
        close();
        super.onDestroy();
    }
}
