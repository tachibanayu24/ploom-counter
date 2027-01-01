package dev.tachibanayu24.probe;

import android.app.Instrumentation;
import android.os.Bundle;
import android.bluetooth.*;
import android.util.Log;
import java.util.*;
import java.util.concurrent.*;

public class ConnectedProbe extends Instrumentation {
    final CountDownLatch done = new CountDownLatch(1);
    final Queue<BluetoothGattCharacteristic> queue=new ArrayDeque<>();
    String address;
    boolean listen;
    @Override public void onCreate(Bundle args) {
        address=args.getString("address");
        listen="true".equals(args.getString("listen"));
        start();
    }
    @Override public void onStart() {
        BluetoothManager mgr=getTargetContext().getSystemService(BluetoothManager.class);
        BluetoothDevice d=mgr.getAdapter().getBondedDevices().stream().filter(it -> it.getName()!=null && it.getName().toLowerCase(Locale.ROOT).startsWith("ploom") && it.getAddress().endsWith(address)).findFirst().orElse(null);
        if(d==null){Log.i("PloomCheck","No bonded Ploom");finish(0,new Bundle());return;}
        Log.i("PloomCheck","connected="+mgr.getConnectedDevices(BluetoothProfile.GATT).contains(d)+" bond="+d.getBondState());
        if(d.getName()!=null && d.getName().toLowerCase(Locale.ROOT).startsWith("ploom")) {
            BluetoothGatt g=d.connectGatt(getTargetContext(),false,callback,BluetoothDevice.TRANSPORT_LE);
            try { done.await(listen?100:18,TimeUnit.SECONDS); } catch(InterruptedException e) {Thread.currentThread().interrupt();}
            finally {g.close();}
        }
        finish(0,new Bundle());
    }
    void next(BluetoothGatt g) {
        while(!queue.isEmpty()) if(g.readCharacteristic(queue.remove())) return;
        done.countDown();
    }
    BluetoothGattCallback callback=new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g,int status,int state) {
            Log.i("PloomCheck","status="+status+" state="+state);
            if(state!=2 || !g.discoverServices()) done.countDown();
        }
        @Override public void onServicesDiscovered(BluetoothGatt g,int status) {
            for(BluetoothGattService s:g.getServices()) {
                Log.i("PloomCheck","service "+s.getUuid());
                for(BluetoothGattCharacteristic c:s.getCharacteristics()) {
                    String id=c.getUuid().toString();
                    Log.i("PloomCheck",id+" prop="+c.getProperties());
                    if(listen && id.equals("53654012-a391-4a65-83fa-bc58084aca28")) {
                        Log.i("PloomCheck","local listener="+g.setCharacteristicNotification(c,true));
                    }
                    if(!listen && (c.getProperties()&2)!=0 && !id.matches("00002a(00|25|23).*")) queue.add(c);
                }
            }
            if(!listen) next(g);
        }
        @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c) {
            byte[] data=c.getValue();
            if(data!=null) Log.i("PloomCheck","event bytes="+data.length+" hash="+Arrays.hashCode(data));
        }
        @Override public void onCharacteristicRead(BluetoothGatt g,BluetoothGattCharacteristic c,int status) {
            byte[] b=c.getValue();
            Log.i("PloomCheck","read "+c.getUuid()+" "+status+" size="+(b==null?0:b.length)+" hash="+Arrays.hashCode(b));
            if(!listen) next(g);
        }
    };
}
