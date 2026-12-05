package tv.prism.fn

import android.content.Context
import android.net.Uri
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.common.util.UnstableApi
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.FileLock

/** One Media3 LRU per opaque account UUID. Respect cross-process locks (player lives in :player).
 * LRU opens lazily on Media3 loader threads and closes when last open stream finishes. */
@androidx.annotation.OptIn(UnstableApi::class)
internal object FnCaches {
    private class Entry(val cache:SimpleCache,val file:RandomAccessFile,val lock:FileLock,val db:StandaloneDatabaseProvider,val limit:Int,var refs:Int=1)
    private val entries=mutableMapOf<String,Entry>()
    private fun folder(c:Context,id:String):File {
        require(id.matches(Regex("[0-9a-f-]{36}")));return File(File(c.cacheDir,"aura-fn-audio"),id)
    }
    private fun lock(c:Context,id:String):Pair<RandomAccessFile,FileLock>? {
        val d=File(c.noBackupFilesDir,"fn-cache-locks").apply { mkdirs() }
        val f=RandomAccessFile(File(d,id),"rw")
        try { val l=f.channel.tryLock(); if(l!=null)return f to l } catch(_:java.nio.channels.OverlappingFileLockException){}
        f.close();return null
    }
    @Synchronized fun acquire(c:Context,id:String,limit:Int):SimpleCache? {
        require(limit in listOf(64,256,512))
        val dir=folder(c,id)
        entries[id]?.let { if(it.limit!=limit)return null;it.refs++;return it.cache }
        val (f,l)=lock(c,id) ?: return null
        val db=StandaloneDatabaseProvider(c)
        var cache:SimpleCache?=null
        try {
            cache=SimpleCache(dir,LeastRecentlyUsedCacheEvictor(limit.toLong()*1024*1024),db)
            cache.checkInitialization();entries[id]=Entry(cache,f,l,db,limit);return cache
        } catch(_:Exception){try {cache?.release()} finally { db.close();l.release();f.close() };return null}
    }
    @Synchronized fun release(c:Context,id:String) {
        val e=entries[id] ?: return
        if(--e.refs>0)return
        entries.remove(id)
        try {e.cache.release()} finally {e.db.close(); e.lock.release();e.file.close()}
        // A profile can be disabled/removed in the UI process while this stream has a live read.
        if(runCatching {FnMusic.get(c).cacheLimitMiB(id)==0}.getOrDefault(false)) purge(c,id)
    }
    @Synchronized fun purge(c:Context,id:String) {
        val dir=folder(c,id);if(!dir.exists() || entries.containsKey(id))return
        val (f,l)=lock(c,id) ?:return
        try { val db=StandaloneDatabaseProvider(c);try{SimpleCache.delete(dir,db)}finally{db.close()} }
        finally{l.release();f.close()}
    }
    fun cleanOrphans(c:Context,limits:Map<String,Int>) {
        File(c.cacheDir,"aura-fn-audio").listFiles()?.filter {it.name.matches(Regex("[0-9a-f-]{36}")) && (limits[it.name]?:0)==0}?.forEach {purge(c,it.name)}
    }
}

/** Auth and revision validation precede cache reads; never use stale bytes or shared CDN URLs as keys. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class FnCachedSource(private val context:Context):DataSource {
    private val repo=FnMusic.get(context)
    private val listeners=mutableListOf<TransferListener>()
    private var delegate:DataSource?=null
    private var held:String?=null
    override fun addTransferListener(transferListener:TransferListener){ listeners+=transferListener;delegate?.addTransferListener(transferListener) }
    override fun open(dataSpec:DataSpec):Long {
        check(delegate==null)
        val uri=dataSpec.uri
        require(uri.host==FnMusic.HOST && uri.pathSegments.size==3 && uri.pathSegments[0]=="audio")
        val id=uri.pathSegments[1];val guid=uri.pathSegments[2]
        val limit=repo.cacheLimitMiB(id)
        var spec=dataSpec
        var source:DataSource?=null
        if(limit>0) {
            // 1-byte validation also proves access now. If validator missing, use original stream without disk cache.
            val validator=repo.openResource(id,guid,false,"bytes=0-0").use { r->
                if(r.code==401 || r.code==403) throw IOException("服务器未授权这首歌曲")
                if(r.code!=206 || r.body?.contentType()?.type in listOf("text","image") || r.body?.contentType()?.subtype?.contains("json")==true) return@use null
                val size=Regex("bytes 0-0/(\\d+)",RegexOption.IGNORE_CASE).matchEntire(r.header("Content-Range").orEmpty())?.groupValues?.get(1) ?:return@use null
                val tag=r.header("ETag")?.takeIf {it.startsWith('"') && it.endsWith('"')} ?: r.header("Last-Modified")?.takeIf(String::isNotBlank) ?:return@use null
                "$size:$tag"
            }
            if(validator!=null) {
                val cache=FnCaches.acquire(context,id,limit)
                if(cache!=null) {
                    held=id
                    spec=dataSpec.buildUpon().setKey(listOf(id,guid,validator).joinToString("|").sha256())
                        .setHttpRequestHeaders(dataSpec.httpRequestHeaders + ("X-Aura-Cache-Revision" to validator)).build()
                    source=CacheDataSource.Factory().setCache(cache).setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                        .setUpstreamDataSourceFactory { FnMediaDataSource(context) }.createDataSource()
                }
            }
        }
        val actual=source ?: FnMediaDataSource(context)
        delegate=actual
        return try {listeners.forEach(actual::addTransferListener);actual.open(spec)} catch(t:Throwable) {close();throw t}
    }
    override fun read(buffer:ByteArray,offset:Int,length:Int):Int=(delegate ?: throw IOException("未打开")).read(buffer,offset,length)
    override fun getUri():Uri?=delegate?.uri
    override fun close(){ try {delegate?.close()}finally {delegate=null;held?.let {FnCaches.release(context,it)};held=null} }
}
