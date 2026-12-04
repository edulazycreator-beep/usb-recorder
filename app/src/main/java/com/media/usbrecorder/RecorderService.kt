package com.media.usbrecorder

import android.app.*
import android.content.*
import android.media.*
import android.os.*
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.*
import java.nio.*
import kotlin.math.*

data class Session(val active:Boolean=false,val paused:Boolean=false,val seconds:Long=0,val level:Float=0f,val message:String="Siap • hubungkan input USB",val route:String="",val revision:Int=0)
object RecorderState { val state=MutableStateFlow(Session()) }
class RecorderService:Service(){
    private val am by lazy { getSystemService(AudioManager::class.java) }
    @Volatile private var running=false
    @Volatile private var paused=false
    private var worker:Thread?=null
    private var wake:PowerManager.WakeLock?=null
    @Volatile private var routeVerified=false
    private var deviceId=-1
    private val handler=Handler(Looper.getMainLooper())
    private val callback=object:AudioDeviceCallback(){override fun onAudioDevicesRemoved(devices:Array<out AudioDeviceInfo>){if(running && devices.any{it.id==deviceId}){failure="USB terputus. Rekaman dihentikan.";running=false}}}
    @Volatile private var failure:String?=null
    override fun onBind(intent:Intent?)=null
    override fun onCreate(){super.onCreate();getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("record","Rekaman USB",NotificationManager.IMPORTANCE_LOW));am.registerAudioDeviceCallback(callback,handler)}
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        when(intent?.action){
            "start" -> if(worker==null){
                deviceId=intent.getIntExtra("device",-1)
                try{
                    if(Build.VERSION.SDK_INT>=29)startForeground(1,notification(false),android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(1,notification(false))
                    wake=getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"USBRecorder:record").apply{acquire(12*60*60*1000L)}
                    running=true;paused=false;failure=null;routeVerified=false
                    RecorderState.state.value=Session(active=true,message="Memverifikasi jalur USB…")
                    worker=Thread{capture()}.also{it.start()}
                }catch(e:Exception){RecorderState.state.value=Session(message="Tidak dapat memulai: ${e.message}");stopSelf()}
            }
            "pause" -> {paused=true;publishPause()}
            "resume" -> {paused=false;publishPause()}
            "stop" -> running=false
        }
        return START_NOT_STICKY
    }
    private fun publishPause(){if(!running)return;RecorderState.state.value=RecorderState.state.value.copy(paused=paused,level=0f);getSystemService(NotificationManager::class.java).notify(1,notification(paused))}
    private fun notification(pause:Boolean):Notification{
        fun action(name:String)=PendingIntent.getService(this,name.hashCode(),Intent(this,RecorderService::class.java).setAction(name),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this,"record").setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("USB Recorder").setContentText(if(pause)"Dijeda • USB tetap dipantau" else "Merekam input USB • WAV PCM").setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).addAction(0,if(pause)"Lanjut" else "Jeda",action(if(pause)"resume" else "pause")).addAction(0,"Stop",action("stop")).build()
    }
    private fun usb(d:AudioDeviceInfo?)=d!=null && (d.type==AudioDeviceInfo.TYPE_USB_DEVICE || d.type==AudioDeviceInfo.TYPE_USB_HEADSET || d.type==AudioDeviceInfo.TYPE_USB_ACCESSORY)
    private fun capture(){
        var recorder:AudioRecord?=null;var out:RandomAccessFile?=null;var file:File?=null;var bytes=0L;var rate=48000;var channels=2
        try{
            val device=am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull{it.id==deviceId && usb(it)}?:error("Input USB tidak tersedia. Mikrofon internal tidak digunakan.")
            for(config in listOf(48000 to 2,48000 to 1,44100 to 2,44100 to 1)){
                val mask=if(config.second==2)AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
                val min=AudioRecord.getMinBufferSize(config.first,mask,AudioFormat.ENCODING_PCM_16BIT)
                if(min<=0)continue
                try{
                    val candidate=AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.UNPROCESSED).setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(config.first).setChannelMask(mask).build()).setBufferSizeInBytes(max(min*2,8192)).build()
                    if(candidate.state==AudioRecord.STATE_INITIALIZED && candidate.setPreferredDevice(device)){recorder=candidate;rate=config.first;channels=config.second;break}else candidate.release()
                }catch(_:IllegalArgumentException){}
            }
            val rec=recorder?:error("Format USB tidak didukung (48/44,1 kHz, PCM16 mono/stereo).")
            rec.addOnRoutingChangedListener(AudioRouting.OnRoutingChangedListener { routing ->
                if(routeVerified && running && (!usb(routing.routedDevice) || routing.routedDevice?.id!=deviceId)){ failure="Jalur USB berubah; rekaman dihentikan.";running=false }
            },handler)
            rec.startRecording();check(rec.recordingState==AudioRecord.RECORDSTATE_RECORDING){"AudioRecord gagal berjalan"}
            val buffer=ShortArray(2048)
            // Discard startup buffers until an actual USB route has been confirmed.
            val deadline=System.currentTimeMillis()+2500
            while(running && rec.routedDevice==null && System.currentTimeMillis()<deadline){check(rec.read(buffer,0,buffer.size)>0){"Input gagal dibaca"}}
            check(running){failure?:"Dibatalkan"}
            check(usb(rec.routedDevice) && rec.routedDevice?.id==deviceId){"Routing USB gagal; rekaman dibatalkan, bukan memakai mikrofon internal."}
            routeVerified=true
            val folder=File(filesDir,"recordings").apply{mkdirs()}
            file=File.createTempFile("USB_${java.text.SimpleDateFormat("yyyyMMdd_HHmmss",java.util.Locale.US).format(java.util.Date())}_", ".wav.part", folder)
            out=RandomAccessFile(file,"rw");out.setLength(0);out.write(ByteArray(44))
            val route="${device.productName} • ${rate/1000f} kHz • ${if(channels==2)"Stereo" else "Mono"} • PCM16"
            var last=0L;var checkpoint=0L
            while(running){
                check(usb(rec.routedDevice) && rec.routedDevice?.id==deviceId){"Jalur USB berubah"}
                val n=rec.read(buffer,0,buffer.size)
                check(n>0){"Pembacaan audio gagal ($n)"}
                check(usb(rec.routedDevice) && rec.routedDevice?.id==deviceId){"Jalur audio berubah. Rekaman dihentikan untuk melindungi sumber USB."}
                if(!running)break
                if(!paused){
                    check(bytes+n*2<0xFFFFFF00L){"Batas WAV 4 GB tercapai"}
                    val raw=ByteBuffer.allocate(n*2).order(ByteOrder.LITTLE_ENDIAN)
                    for(i in 0 until n)raw.putShort(buffer[i]);out.write(raw.array());bytes+=n*2
                }
                val now=System.currentTimeMillis()
                if(now-checkpoint>1000){header(out,bytes,rate,channels);checkpoint=now}
                if(now-last>60){var peak=0;for(i in 0 until n)peak=max(peak,abs(buffer[i].toInt()));RecorderState.state.value=Session(true,paused,bytes/(rate*channels*2),if(paused)0f else peak/32768f,if(paused)"Dijeda" else "Merekam",route);last=now}
            }
        }catch(e:Exception){failure=e.message?:"Kesalahan audio"}
        finally{
            try{recorder?.stop()}catch(_:Exception){};recorder?.release()
            try{out?.let{header(it,bytes,rate,channels);it.close()};file?.let{if(bytes>0)check(it.renameTo(File(it.parentFile,it.name.removeSuffix(".part")))){"Pemindahan file gagal; file parsial dipertahankan"}else it.delete()}}catch(e:Exception){failure="Gagal menutup WAV: ${e.message}"}
            running=false
            handler.post{wake?.let{if(it.isHeld)it.release()};RecorderState.state.value=Session(message=failure?:"Rekaman disimpan",revision=RecorderState.state.value.revision+1);stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()}
        }
    }
    private fun header(f:RandomAccessFile,size:Long,rate:Int,channels:Int){val position=f.filePointer;val b=ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);b.put("RIFF".toByteArray()).putInt((size+36).toInt()).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(channels.toShort()).putInt(rate).putInt(rate*channels*2).putShort((channels*2).toShort()).putShort(16).put("data".toByteArray()).putInt(size.toInt());f.seek(0);f.write(b.array());f.seek(max(44L,position))}
    override fun onDestroy(){running=false;am.unregisterAudioDeviceCallback(callback);wake?.let{if(it.isHeld)it.release()};super.onDestroy()}
}
