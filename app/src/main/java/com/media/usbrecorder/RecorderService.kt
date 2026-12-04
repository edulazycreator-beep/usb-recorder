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

data class Session(val active:Boolean=false,val paused:Boolean=false,val seconds:Long=0,val level:Float=0f,val message:String="Siap • hubungkan input USB",val route:String="",val revision:Int=0,val dbfs:Float=-96f,val clipped:Boolean=false,val waveform:List<Float> = emptyList(),val remainingSeconds:Long=0,val format:String="")
object RecorderState { @Volatile var gainDb:Float=0f; val state=MutableStateFlow(Session()) }
class RecorderService:Service(){
    private val am by lazy { getSystemService(AudioManager::class.java) }
    @Volatile private var running=false
    @Volatile private var paused=false
    private var worker:Thread?=null
    private var wake:PowerManager.WakeLock?=null
    @Volatile private var routeVerified=false
    private var deviceId=-1
    private var rate=48000; private var channels=2; private var bits=16
    private val handler=Handler(Looper.getMainLooper())
    private val callback=object:AudioDeviceCallback(){override fun onAudioDevicesRemoved(devices:Array<out AudioDeviceInfo>){if(running && devices.any{it.id==deviceId}){failure="USB terputus. Rekaman dihentikan.";running=false}}}
    @Volatile private var failure:String?=null
    override fun onBind(intent:Intent?)=null
    override fun onCreate(){super.onCreate();getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("record","Rekaman USB",NotificationManager.IMPORTANCE_LOW));am.registerAudioDeviceCallback(callback,handler)}
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        when(intent?.action){
            "start" -> if(worker==null){
                deviceId=intent.getIntExtra("device",-1)
                rate=intent.getIntExtra("rate",48000);channels=intent.getIntExtra("channels",2);bits=intent.getIntExtra("bits",16)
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
        var recorder:AudioRecord?=null;var out:RandomAccessFile?=null;var file:File?=null;var bytes=0L
        val width=bits/8;val frame=channels*width;val byteRate=rate.toLong()*frame
        try{
            check(rate in listOf(44100,48000,96000) && channels in 1..2 && bits in listOf(16,24)){"Format tidak valid"}
            check(bits!=24 || Build.VERSION.SDK_INT>=31){"PCM24 packed membutuhkan Android 12/API31+. Pilih PCM16."}
            val encoding=if(bits==24)AudioFormat.ENCODING_PCM_24BIT_PACKED else AudioFormat.ENCODING_PCM_16BIT
            val device=am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull{it.id==deviceId && it.isSource && usb(it)}?:error("Input USB tidak tersedia. Mikrofon internal tidak digunakan.")
            check(device.sampleRates.isEmpty() || rate in device.sampleRates){"USB tidak mengiklankan $rate Hz. Pilih format lain."}
            check(device.channelCounts.isEmpty() || channels in device.channelCounts){"Jumlah kanal tidak didukung USB."}
            check(device.encodings.isEmpty() || encoding in device.encodings){"USB tidak mengiklankan PCM$bits. Tidak ada fallback otomatis."}
            val mask=if(channels==2)AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
            val minimum=AudioRecord.getMinBufferSize(rate,mask,encoding)
            check(minimum>0){"AudioRecord menolak format. Tidak ada fallback otomatis."}
            val block=rate/50*frame
            val rec=AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.UNPROCESSED)
                .setAudioFormat(AudioFormat.Builder().setEncoding(encoding).setSampleRate(rate).setChannelMask(mask).build())
                .setBufferSizeInBytes(max(minimum*2,block*4)).build()
            recorder=rec
            check(rec.state==AudioRecord.STATE_INITIALIZED && rec.setPreferredDevice(device)){"Gagal membuka format USB; tidak fallback ke mic."}
            check(rec.sampleRate==rate && rec.channelCount==channels && rec.audioFormat==encoding){"Format AudioRecord berbeda; dibatalkan."}
            rec.addOnRoutingChangedListener(AudioRouting.OnRoutingChangedListener { routing ->
                if(routeVerified && running && (!usb(routing.routedDevice) || routing.routedDevice?.id!=deviceId)){ failure="Jalur USB berubah; rekaman dihentikan.";running=false }
            },handler)
            rec.startRecording();check(rec.recordingState==AudioRecord.RECORDSTATE_RECORDING){"AudioRecord gagal berjalan"}
            val buffer=ByteBuffer.allocateDirect(block).order(ByteOrder.nativeOrder())
            val raw=ByteArray(block)
            fun readBlock():Int {
                val end=SystemClock.elapsedRealtime()+3000
                while(running && SystemClock.elapsedRealtime()<end){
                    buffer.clear()
                    val got=rec.read(buffer,block,AudioRecord.READ_NON_BLOCKING)
                    if(got!=0)return got
                    Thread.sleep(5)
                }
                if(!running)return 0
                error("USB tidak mengirim audio selama 3 detik")
            }
            val deadline=SystemClock.elapsedRealtime()+2500
            while(running && rec.routedDevice==null && SystemClock.elapsedRealtime()<deadline){check(readBlock()>0){"Input gagal dibaca"}}
            fun validRoute()=usb(rec.routedDevice) && rec.routedDevice?.id==deviceId
            check(running && validRoute()){"Rute bukan USB terpilih. Rekaman dibatalkan."}
            routeVerified=true
            check(readBlock()>0 && validRoute()){"Verifikasi USB gagal"}
            val route=device.productName.toString()
            val format="$rate Hz • ${if(channels==2) "Stereo" else "Mono"} • PCM$bits (AudioRecord/WAV)"
            val folder=File(filesDir,"recordings").apply{mkdirs()}
            file=File.createTempFile("USB_${java.text.SimpleDateFormat("yyyyMMdd_HHmmss",java.util.Locale.US).format(java.util.Date())}_", ".wav.part",folder)
            out=RandomAccessFile(file,"rw");header(out,0,rate,channels);out.seek(44)
            var last=0L;var checkpoint=0L;var clipUntil=0L;var remaining=0L
            var available=0L;var storageCheck=0L
            val wave=ArrayDeque<Float>();var peakWindow=0f
            while(running){
                check(validRoute()){"Jalur USB berubah"}
                val n=readBlock()
                if(!running)break
                check(n>0 && n%frame==0){"Pembacaan audio gagal/tidak sejajar frame: $n"}
                check(validRoute()){"USB terputus / jalur berubah"}
                if(!running)break
                val now=SystemClock.elapsedRealtime()
                if(now-storageCheck>=1000){available=(StatFs(filesDir.path).availableBytes-16L*1024*1024).coerceAtLeast(0);storageCheck=now}
                val isPaused=paused
                if(!isPaused){
                    check(bytes+n<=0xFFFFFF00L){"Batas RIFF WAV hampir 4 GiB tercapai"}
                    check(available>=n){"Ruang penyimpanan hampir habis"}
                    buffer.position(0)
                    val scale=10.0.pow(RecorderState.gainDb.coerceIn(-24f,12f)/20.0)
                    val full=if(bits==24)8388608 else 32768
                    var peak=0f
                    for(i in 0 until n step width){
                        val value=if(width==2)buffer.short.toInt() else {
                            val a=buffer.get().toInt() and 255;val b=buffer.get().toInt() and 255;val c=buffer.get().toInt()
                            if(ByteOrder.nativeOrder()==ByteOrder.LITTLE_ENDIAN) a or (b shl 8) or (c shl 16)
                            else (a shl 16 or (b shl 8) or (c and 255)).let{(it shl 8) shr 8}
                        }
                        val amplified=value*scale
                        if(value<=-full || value>=full-1 || amplified<=-full || amplified>=full-1)clipUntil=now+1500
                        val sample=amplified.roundToInt().coerceIn(-full,full-1)
                        peak=max(peak,abs(sample.toFloat())/full)
                        for(j in 0 until width)raw[i+j]=(sample shr (8*j)).toByte()
                    }
                    out.write(raw,0,n);bytes+=n;available-=n
                    peakWindow=max(peakWindow,peak)
                    wave.addLast(peak);if(wave.size>96)wave.removeFirst()
                }
                remaining=min(available,(0xFFFFFF00L-bytes).coerceAtLeast(0))/byteRate
                if(now-checkpoint>=1000){header(out,bytes,rate,channels);checkpoint=now}
                if(now-last>=70){
                    val level=if(isPaused)0f else peakWindow
                    RecorderState.state.value=Session(active=true,paused=isPaused,seconds=bytes/byteRate,level=level,
                        message=if(isPaused)"Dijeda" else "Merekam",route=route,format=format,
                        dbfs=if(level>0)max(-96f,20f*log10(level)) else -96f,clipped=now<clipUntil,
                        waveform=wave.toList(),remainingSeconds=remaining)
                    peakWindow=0f;last=now
                }
            }
        }catch(e:Exception){failure=e.message?:"Kesalahan audio"}
        finally{
            try{recorder?.stop()}catch(_:Exception){};recorder?.release()
            try{out?.let{if(bytes%2L!=0L){it.seek(44+bytes);it.write(0)};header(it,bytes,rate,channels);it.close()};file?.let{if(bytes>0)check(it.renameTo(File(it.parentFile,it.name.removeSuffix(".part")))){"Pemindahan file gagal; file parsial dipertahankan"}else it.delete()}}catch(e:Exception){failure="Gagal menutup WAV: ${e.message}"}
            running=false
            handler.post{wake?.let{if(it.isHeld)it.release()};RecorderState.state.value=Session(message=failure?:"Rekaman disimpan",revision=RecorderState.state.value.revision+1);stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()}
        }
    }
    private fun header(f:RandomAccessFile,size:Long,rate:Int,channels:Int){val position=f.filePointer;val b=ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);b.put("RIFF".toByteArray()).putInt((size+36+(size and 1L)).toInt()).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(channels.toShort()).putInt(rate).putInt(rate*channels*(bits/8)).putShort((channels*(bits/8)).toShort()).putShort(bits.toShort()).put("data".toByteArray()).putInt(size.toInt());f.seek(0);f.write(b.array());f.seek(max(44L,position))}
    override fun onDestroy(){running=false;am.unregisterAudioDeviceCallback(callback);wake?.let{if(it.isHeld)it.release()};super.onDestroy()}
}
