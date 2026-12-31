@file:Suppress("DEPRECATION")
package jp.ichan.folio
import android.app.*
import android.content.*
import android.content.res.Configuration
import android.database.MatrixCursor
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.*
import android.provider.DocumentsContract as DC
import android.provider.OpenableColumns as OC
import android.view.*
import android.widget.*
import android.text.*
import android.text.format.Formatter
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import org.json.*

fun mime(n:String)=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(n.substringAfterLast('.').lowercase())?:"application/octet-stream"
class Copies:ContentProvider(){
 override fun onCreate()=true
 fun file(u:Uri):File {
 val key=UUID.fromString(u.pathSegments.first()).toString()
 return File(context!!.filesDir,key)
 }
 override fun openFile(u:Uri,mode:String):ParcelFileDescriptor{
 require(mode=="r")
 return ParcelFileDescriptor.open(file(u),ParcelFileDescriptor.MODE_READ_ONLY)
 }
 override fun getType(u:Uri)=mime(u.lastPathSegment?:"")
 override fun query(u:Uri,p:Array<out String>?,s:String?,a:Array<out String>?,o:String?)=MatrixCursor(arrayOf(OC.DISPLAY_NAME,OC.SIZE)).apply{addRow(arrayOf<Any>(u.lastPathSegment?:"file",file(u).length()))}
 override fun insert(u:Uri,v:ContentValues?):Uri?=null
 override fun delete(u:Uri,s:String?,a:Array<out String>?)=0
 override fun update(u:Uri,v:ContentValues?,s:String?,a:Array<out String>?)=0
}
data class Item(val id:String,val name:String,val folder:String,val source:String,val date:Long){
 val ext get()=name.substringAfterLast('.',"").lowercase()
 fun uri()=Uri.parse("content://jp.ichan.folio.v11.copies/$id").buildUpon().appendPath(name).build()
}
class Main:Activity(){
 val pref by lazy{getSharedPreferences("library",0)}
 val imports=Executors.newSingleThreadExecutor()
 val work=Executors.newSingleThreadExecutor()
 val items=mutableListOf<Item>()
 val folders=mutableSetOf<String>()
 lateinit var root:LinearLayout
 val dark get()=when(pref.getString("theme","System")){"Dark"->true;"Light"->false;else->resources.configuration.uiMode and 48==32}
 val bg get()=Color.parseColor(if(dark)"#0E1421" else "#F4F7FD")
 val paper get()=Color.parseColor(if(dark)"#1D273A" else "#FFFFFF")
 val ink get()=Color.parseColor(if(dark)"#F3F6FF" else "#16223B")
 val muted get()=Color.parseColor(if(dark)"#B5C3DC" else "#586982")
 val blue get()=Color.parseColor(if(dark)"#8DB8FF" else "#235BE4")
 val accent=Color.rgb(34,91,229)
 var folder=""
 var query=""
 var current:Item?=null
 @Volatile var generation=0
 var player:VideoView?=null
 var export:Item?=null
 var busy=false
 fun dp(x:Int)=(x*resources.displayMetrics.density).toInt()
 fun card(c:Int)=GradientDrawable().apply{setColor(c);cornerRadius=dp(16).toFloat()}
 fun box(horizontal:Boolean=false)=LinearLayout(this).apply{orientation=if(horizontal)0 else 1;gravity=Gravity.CENTER_VERTICAL}
 fun LinearLayout.put(v:View,w:Int=-1,h:Int=-2,weight:Float=0f,gap:Int=0){addView(v,LinearLayout.LayoutParams(w,h,weight).apply{setMargins(dp(gap),dp(gap),dp(gap),dp(gap))})}
 fun label(s:String,size:Int=16,c:Int=ink,b:Boolean=false)=TextView(this).apply{text=s;textSize=size.toFloat();setTextColor(c);if(b)setTypeface(null,1);setPadding(dp(8),dp(5),dp(8),dp(5))}
 fun btn(s:String,primary:Boolean=false,fn:()->Unit)=label(s,15,if(primary)Color.WHITE else blue,true).apply{gravity=17;background=card(if(primary)accent else paper);minHeight=dp(48);setOnClickListener{fn()}}
 fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
 fun choose(title:String,options:List<String>,fn:(Int)->Unit){AlertDialog.Builder(this).setTitle(title).setItems(options.toTypedArray()){_,i->fn(i)}.show()}
 fun input(title:String,initial:String="",fn:(String)->Unit){
 val e=EditText(this).apply{setSingleLine();setText(initial)}
 AlertDialog.Builder(this).setTitle(title).setView(e).setPositiveButton("Save"){_,_->e.text.toString().trim().replace("/","-").take(160).takeIf{it.isNotBlank()}?.let(fn)}.setNegativeButton("Cancel",null).show()
 }
 fun save(){
 val array=JSONArray()
 for(i in items)array.put(JSONArray(listOf(i.id,i.name,i.folder,i.source,i.date)))
 pref.edit().putString("items",array.toString()).putStringSet("folders",folders.toSet()).apply()
 }
 override fun onCreate(s:Bundle?){
 super.onCreate(s)
 setTheme(if(dark)android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar)
 root=box()
 setContentView(root)
 root.setOnApplyWindowInsetsListener{v,i->v.setPadding(i.systemWindowInsetLeft+dp(10),i.systemWindowInsetTop+dp(8),i.systemWindowInsetRight+dp(10),i.systemWindowInsetBottom+dp(8));i}
 window.decorView.systemUiVisibility=if(dark)0 else 8208
 val a=JSONArray(pref.getString("items","[]"))
 repeat(a.length()){val j=a.getJSONArray(it);items.add(Item(j.getString(0),j.getString(1),j.getString(2),j.getString(3),j.getLong(4)))}
 folders.addAll(pref.getStringSet("folders",emptySet())!!)
 home()
 val incoming=when(intent.action){
 Intent.ACTION_VIEW->listOfNotNull(intent.data)
 Intent.ACTION_SEND->listOfNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
 Intent.ACTION_SEND_MULTIPLE->intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
 else->emptyList()
 }.filter{it.scheme=="content"&&it.authority!="jp.ichan.folio.v11.copies"}
 if(incoming.isNotEmpty()){intent=Intent();importFiles(incoming)}
 else pref.getString("tree",null)?.let{scan(Uri.parse(it),true)}
 }
 var onClose:(()->Unit)?=null
 fun reset(){
 onClose?.invoke();onClose=null
 generation++
 player?.stopPlayback();player=null
 root.removeAllViews();root.setBackgroundColor(bg)
 }
 override fun onBackPressed(){when{current!=null->home();folder!=""||query!=""->{folder="";query="";home()};else->super.onBackPressed()}}
 override fun onPause(){player?.pause();super.onPause()}
 override fun onDestroy(){onClose?.invoke();onClose=null;generation++;player?.stopPlayback();imports.shutdown();work.shutdown();super.onDestroy()}
 fun home(){
 reset();current=null
 val grid=pref.getBoolean("grid",false)
 root.put(box(true).apply{
 put(ImageView(context).apply{setImageDrawable(applicationInfo.loadIcon(packageManager))},dp(42),dp(42))
 put(label("Folio",27,ink,true),0,-2,1f)
 put(btn(if(grid)"List" else "Grid"){pref.edit().putBoolean("grid",!grid).apply();home()},-2,-2,0f,3)
 put(btn("Settings"){settings()},-2)
 })
 root.put(btn("Open document",true){pick()},-1,dp(52),0f,4)
 root.put(label(if(folder=="")"My files" else "‹  $folder",24,ink,true).apply{setOnClickListener{folder="";home()}})
 val search=EditText(this).apply{hint="Search files";setText(query);setSingleLine();setTextColor(ink);setHintTextColor(muted);background=card(paper);setPadding(dp(16),0,dp(16),0)}
 root.put(search,-1,dp(48),0f,4)
 val list=ListView(this).apply{divider=null;dividerHeight=0}
 root.put(list,-1,0,1f)
 fun refresh(){
 val entries=mutableListOf<Any>()
 if(folder==""&&query=="")entries.addAll(folders.sorted())
 entries.addAll(items.filter{(folder==""||folder==it.folder)&&it.name.contains(query,true)}.sortedByDescending{it.date})
 val cols=if(grid)2 else 1
 list.adapter=object:BaseAdapter(){
 override fun getCount()=maxOf(1,(entries.size+cols-1)/cols)
 override fun getItem(i:Int)=i
 override fun getItemId(i:Int)=i.toLong()
 override fun getView(i:Int,old:View?,parent:ViewGroup):View{
 if(entries.isEmpty())return box().apply{
 setPadding(0,dp(72),0,0)
 put(ImageView(context).apply{setImageDrawable(applicationInfo.loadIcon(packageManager))},-1,dp(82))
 put(label(if(query=="")"Add your first file" else "No matches",21,ink,true).apply{gravity=17})
 put(label(if(query=="")"Your copies stay on this device." else "Try a different name.",15,muted).apply{gravity=17})
 }
 return box(true).apply{
 for(k in 0 until cols){
 val entry=entries.getOrNull(i*cols+k)
 if(entry==null){put(Space(context),0,-2,1f);continue}
 val f=entry as? Item
 val title=f?.name?:entry.toString()
 val meta=if(f==null)"Folder  ·  "+items.count{it.folder==title} else Formatter.formatShortFileSize(this@Main,File(filesDir,f.id).length())+(if(f.folder!="")"  ·  "+f.folder else "")
 val tile=box(!grid).apply{
 background=card(paper);setPadding(dp(6),dp(9),dp(6),dp(9))
 val tag=f?.ext?.uppercase()?.take(5)?:"DIR"
 val color=when(tag){"PDF"->0xffce394d.toInt();"XLSX","CSV","ODS"->0xff14835b.toInt();"PPTX"->0xffc45327.toInt();else->accent}
 put(label(tag.ifBlank{"FILE"},12,Color.WHITE,true).apply{background=card(color);gravity=17},dp(60),dp(46))
 val info=box().apply{put(label(title,16,ink,true).apply{maxLines=2;ellipsize=TextUtils.TruncateAt.END});put(label(meta,12,muted).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END})}
 if(grid)put(info) else put(info,0,-2,1f)
 put(btn("•••"){if(f!=null)menu(f) else folderMenu(title)}.apply{contentDescription="Options for $title"},if(grid)-1 else dp(48))
 setOnClickListener{if(f==null){folder=title;home()}else open(f)}
 }
 put(tile,0,-2,1f,4)
 }
 }
 }
 }
 }
 search.addTextChangedListener(object:TextWatcher{
 override fun onTextChanged(t:CharSequence?,a:Int,b:Int,c:Int){query=t.toString();refresh()}
 override fun beforeTextChanged(t:CharSequence?,a:Int,b:Int,c:Int){}
 override fun afterTextChanged(t:Editable?){}
 })
 refresh()
 root.put(box(true).apply{
 put(btn("History"){history()},0,-2,1f,3)
 put(btn("+  Add files",true){add()},0,-2,1.45f,3)
 })
 }
 fun history(){
 val h=items.filter{pref.contains("seen"+it.id)}.sortedByDescending{pref.getLong("seen"+it.id,0)}
 if(h.isEmpty())return toast("No recently opened files")
 choose("History",h.map{it.name}+listOf("Clear history")){i->if(i<h.size)open(h[i]) else h.forEach{pref.edit().remove("seen"+it.id).remove("pos"+it.id).apply()}}
 }
 fun settings(){
 val auto=pref.getBoolean("auto",true)
 choose("Folio settings",listOf("Appearance  ·  "+pref.getString("theme","System"),"Remember history  ·  "+if(auto)"On" else "Off","Supported formats","Disconnect linked folder","Storage  ·  "+Formatter.formatFileSize(this,items.sumOf{File(filesDir,it.id).length()}))){when(it){
 0->choose("Appearance",listOf("System","Light","Dark")){pref.edit().putString("theme",listOf("System","Light","Dark")[it]).apply();recreate()}
 1->pref.edit().putBoolean("auto",!auto).apply()
 2->AlertDialog.Builder(this).setTitle("Offline previews").setMessage("PDF, Android images and media, text and code, CSV, TSV, ZIP, TTF and OTF. Word, PowerPoint, Excel XML and ODS previews show text and values only. Use Open with for other formats.").setPositiveButton("OK",null).show()
 3->disconnect()
 4->toast("Removing a copy leaves the original unchanged.")
 }}
 }
 fun disconnect(){pref.getString("tree",null)?.let{runCatching{contentResolver.releasePersistableUriPermission(Uri.parse(it),1)}};pref.edit().remove("tree").apply()}
 fun change(old:Item,new:Item){items[items.indexOf(old)]=new;save()}
 fun folderMenu(n:String){choose(n,listOf("Rename folder","Dissolve folder and keep files")){i->
 fun rename(next:String){folders.remove(n);if(next!="")folders.add(next);items.replaceAll{if(it.folder==n)it.copy(folder=next) else it};save();home()}
 if(i==0)input("Rename folder",n){rename(it)}else rename("")
 }}
 fun external(f:Item,share:Boolean){
 val a=Intent(if(share)Intent.ACTION_SEND else Intent.ACTION_VIEW)
 if(share){a.type=mime(f.name);a.putExtra(Intent.EXTRA_STREAM,f.uri())}else a.setDataAndType(f.uri(),mime(f.name))
 a.clipData=ClipData.newRawUri(f.name,f.uri());a.addFlags(1)
 runCatching{startActivity(Intent.createChooser(a,if(share)"Share" else "Open with"))}.onFailure{toast("No compatible app")}
 }
 fun menu(f:Item){choose(f.name,listOf("Share","Open with","Save a copy","Rename","Move to folder","Remove from Folio")){when(it){
 0->external(f,true)
 1->external(f,false)
 2->{export=f;startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).setType(mime(f.name)).putExtra(Intent.EXTRA_TITLE,f.name),6)}
 3->input("Rename copy",f.name){change(f,f.copy(name=it));home()}
 4->choose("Move to",listOf("My files")+folders.toList()){change(f,f.copy(folder=if(it==0)"" else folders.elementAt(it-1)));home()}
 5->AlertDialog.Builder(this).setMessage("Remove this local copy? Your original will be kept.").setPositiveButton("Remove"){_,_->home();items.remove(f);File(filesDir,f.id).delete();save();home()}.setNegativeButton("Cancel",null).show()
 }}}
 fun pick(){
 startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true),1)
 }
 fun add(){
 if(busy)return toast("Import in progress")
 choose("Add to Folio",listOf("Files","Photos and videos","Music and audio","Import folder","Connect folder","New folder")){i->
 when(i){
 5->input("New folder"){folders.add(it);save();home()}
 3,4->startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(65),i)
 else->startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(if(i==2)"audio/*" else "*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true).apply{if(i==1)putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("image/*","video/*"))},1)
 }
 }
 }
 override fun onActivityResult(req:Int,result:Int,data:Intent?){
 super.onActivityResult(req,result,data)
 if(result!=RESULT_OK||data==null)return
 val uri=data.data
 if(req==1){val clip=data.clipData;importFiles(if(clip==null)listOfNotNull(uri) else List(clip.itemCount){clip.getItemAt(it).uri});return}
 if(uri==null)return
 if(req==6){val f=export?:return;work.execute{val ok=runCatching{contentResolver.openOutputStream(uri)!!.use{o->File(filesDir,f.id).inputStream().use{it.copyTo(o)}}}.isSuccess;runOnUiThread{toast(if(ok)"Copy saved" else "Could not save")}};return}
 if(req==4){disconnect();if(runCatching{contentResolver.takePersistableUriPermission(uri,1)}.isFailure)return toast("Folder access unavailable");pref.edit().putString("tree",uri.toString()).apply()}
 scan(uri,req==4)
 }
 fun scan(tree:Uri,linked:Boolean){
 val known=items.map{it.source}.toSet()
 busy=true
 imports.execute{
 val paths=mutableListOf<Uri>()
 val visited=mutableSetOf<String>()
 fun walk(id:String,depth:Int){
 if(depth>32||!visited.add(id))return
 contentResolver.query(DC.buildChildDocumentsUriUsingTree(tree,id),arrayOf("document_id","mime_type"),null,null,null)?.use{c->
 while(c.moveToNext()&&paths.size<1000){
 val child=c.getString(0)
 if(c.getString(1)==DC.Document.MIME_TYPE_DIR)walk(child,depth+1) else {
 val u=DC.buildDocumentUriUsingTree(tree,child)
 if(!linked||u.toString() !in known)paths.add(u)
 }
 }
 }
 }
 val ok=runCatching{walk(DC.getTreeDocumentId(tree),0)}.isSuccess
 runOnUiThread{busy=false;if(!ok)toast("Unable to read folder")else if(paths.isNotEmpty()&&!isDestroyed)importFiles(paths,false)}
 }
 }
 fun importFiles(uris:List<Uri>,show:Boolean=true){
 if(uris.isEmpty())return
 busy=true
 val dest=folder
 toast("Importing "+uris.size+" file(s)…")
 imports.execute{
 val added=mutableListOf<Item>()
 for(u in uris){
 val id=UUID.randomUUID().toString()
 val out=File(filesDir,id)
 runCatching{
 require(u.scheme=="content")
 val n=runCatching{contentResolver.query(u,null,null,null,null)?.use{val col=it.getColumnIndex(OC.DISPLAY_NAME);if(col>=0&&it.moveToFirst())it.getString(col) else null}}.getOrNull()?.trim()?.takeIf{it.isNotBlank()}?:u.lastPathSegment?.substringAfterLast('/')?:"File"
 contentResolver.openInputStream(u)!!.use{input->out.outputStream().use{o->input.copyTo(o,131072)}}
 val name=runCatching{detect(out,n)}.getOrDefault(n)
 require(out.length()>0)
 added.add(Item(id,name.replace("/","-"),dest,u.toString(),System.currentTimeMillis()))
 }.onFailure{out.delete()}
 }
 runOnUiThread{
 busy=false;items.addAll(added);save()
 if(!isDestroyed){
 if(added.size<uris.size)toast("Imported "+added.size+" of "+uris.size)
 if(current==null){query="";home();if(show&&added.size==1)open(added.first())}
 }
 }
 }
 }

 fun open(f:Item){
 reset();current=f
 val file=File(filesDir,f.id)
 val remember=pref.getBoolean("auto",true)
 if(remember){pref.edit().putLong("seen"+f.id,System.currentTimeMillis()).apply();change(f,f.copy(date=System.currentTimeMillis()));current=items.first{it.id==f.id}}
 val key="pos"+f.id
 var index=if(remember)pref.getInt(key,0) else 0
 var total=1
 var zoom=1f
 var inverted=false
 val ext=f.ext
 val pdf=ext=="pdf"
 val image=ext in "png jpg jpeg bmp webp gif heif heic avif ico apng".split(" ")
 val bar=box(true)
 root.put(bar)
 bar.put(btn("‹"){home()}.apply{contentDescription="Back"},dp(48))
 bar.put(label(f.name,16,ink,true).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.MIDDLE},0,-2,1f)
 bar.put(btn("•••"){menu(current!!)}.apply{contentDescription="File options"},dp(52))
 val stage=FrameLayout(this)
 root.put(stage,-1,0,1f,3)
 if(ext in "mp3 wav ogg m4a aac flac opus mp4 webm mov m4v ogv mkv 3gp".split(" ")){
 val video=VideoView(this);player=video
 val controller=MediaController(this)
 stage.addView(video,FrameLayout.LayoutParams(-1,-1,17))
 video.setMediaController(controller)
 controller.setAnchorView(stage)
 video.setOnErrorListener{_,_,_->toast("Unsupported codec. Try Open with.");true}
 video.setOnPreparedListener{video.start();controller.show(0)}
 video.setVideoPath(file.path)
 return
 }
 val office=ext in "docx docm dotx dotm pptx pptm ppsx ppsm potx potm xlsx xlsm xltx xltm ods zip".split(" ")
 var cached:Preview?=null
 var cachedIndex=-1
 var cachedBitmap:Bitmap?=null
 var titles=listOf<String>()
 var textMode=false
 var reader:Office?=null
 onClose={work.execute{reader?.close()}}
 val status=label("",13,muted,true)
 status.gravity=17
 if(office||pdf)root.put(status)
 val presentation=ext in "pptx pptm ppsx ppsm potx potm".split(" ")
 val spreadsheet=ext in "xlsx xlsm xltx xltm".split(" ")
 val control=box(true)
 val count=btn("1 / 1"){}
 val prev=btn("‹"){}.apply{contentDescription="Previous page"}
 val next=btn("›"){}.apply{contentDescription="Next page"}
 root.put(control)
 fun render(){
 val ticket=++generation
 val requested=index
 val asText=textMode
 stage.removeAllViews()
 stage.addView(ProgressBar(this),FrameLayout.LayoutParams(dp(48),dp(48),17))
 work.execute{
 if(ticket!=generation)return@execute
 var pages=total
 var preview:Preview?=null
 var str=""
 var bitmap:Bitmap?=null
 var font:Typeface?=null
 val result=runCatching{
 when{
 cachedIndex==requested&&(office||pdf||image)->{
 preview=cached
 bitmap=if(asText)null else cachedBitmap
 if(presentation&&!asText&&bitmap==null)bitmap=slide(preview!!,reader!!.zip)
 }
 pdf->ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use{fd->PdfRenderer(fd).use{doc->
 pages=doc.pageCount
 doc.openPage(requested.coerceIn(0,pages-1)).use{page->
 val scale=minOf(2400f/maxOf(page.width,page.height),3.5f)
 bitmap=Bitmap.createBitmap(maxOf(1,(page.width*scale).toInt()),maxOf(1,(page.height*scale).toInt()),Bitmap.Config.ARGB_8888).apply{eraseColor(Color.WHITE);page.render(this,null,null,1)}
 }
 }}
 image->bitmap=ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)){decoder,info,_->decoder.setTargetSampleSize(maxOf(1,(maxOf(info.size.width,info.size.height)+2999)/3000))}
 office->{
 val o=reader?:Office(file,ext).also{reader=it}
 pages=o.pages.size
 require(pages>0){"No slides or sheets found"}
 titles=o.labels.toList()
 val d=o.read(requested.coerceIn(0,pages-1))
 preview=d
 if(presentation&&!asText&&d.parts.isNotEmpty())bitmap=slide(d,o.zip)
 }
 ext=="otf"||ext=="ttf"->{font=Typeface.createFromFile(file);str="Aa Bb Cc Dd Ee Ff Gg Hh Ii Jj Kk Ll Mm Nn Oo Pp Qq Rr Ss Tt Uu Vv Ww Xx Yy Zz\n\n0123456789\n\nதமிழ் எழுத்துகள்\n\nThe quick brown fox jumps over the lazy dog."}
 else->{
 require(ext !in "doc xls xlsb ppt pps pot xlt woff woff2".split(" "))
 val buf=CharArray(1000000)
 val n=file.bufferedReader().use{it.read(buf)}
 str=String(buf,0,maxOf(0,n))
 require(!str.contains('\u0000'))
 if(n==buf.size)str+="\n[Preview limited to one million characters]"
 }
 }
 }
 runOnUiThread{
 if(ticket!=generation||isDestroyed)return@runOnUiThread
 stage.removeAllViews()
 if(result.isFailure){
 stage.addView(box().apply{put(label("${when(result.exceptionOrNull()){is SecurityException->"Locked document. Open an unlocked copy.";is java.util.zip.ZipException->"The file is damaged or encrypted.";else->"Cannot read this file. Try selecting the original again."}}",18,ink,true));put(btn("Open with another app",true){external(current!!,false)})})
 return@runOnUiThread
 }
 total=pages;index=requested.coerceIn(0,total-1)
 if(remember)pref.edit().putInt(key,index).apply()
 cachedIndex=index;cached=preview;cachedBitmap=bitmap
 status.text=(titles.getOrNull(index)?:if(pdf)"Page "+(index+1) else ext.uppercase())+"   ·   "+(zoom*100).toInt()+"%  "+(preview?.note?:"")
 count.text="${index+1} / $total"
 prev.isEnabled=index>0;next.isEnabled=index+1<total
 val doc=preview
 if(doc!=null&&bitmap==null){
 if(doc.parts.isEmpty()&&doc.rows.isEmpty())stage.addView(btn("No readable content · Open with"){external(current!!,false)})
 else stage.addView(if(spreadsheet)grid(doc,zoom) else document(file,doc,zoom))
 return@runOnUiThread
 }
 val scroll=ScrollView(this)
 val across=HorizontalScrollView(this)
 stage.addView(scroll)
 scroll.addView(across)
 val bmp=bitmap
 if(bmp!=null){
 val w=maxOf(1,if(image)minOf(stage.width, (stage.height.toFloat()*bmp.width/bmp.height).toInt()) else stage.width)
 val width=(w*zoom).toInt().coerceAtLeast(1)
 val height=(width.toDouble()*bmp.height/bmp.width).toInt().coerceAtLeast(1)
 val v=ImageView(this).apply{
 setImageBitmap(bmp)
 if(inverted)colorFilter=ColorMatrixColorFilter(floatArrayOf(-1f,0f,0f,0f,255f,0f,-1f,0f,0f,255f,0f,0f,-1f,0f,255f,0f,0f,0f,1f,0f))
 }
 across.addView(v,FrameLayout.LayoutParams(width,height).apply{leftMargin=maxOf(0,(stage.width-width)/2);topMargin=if(image)maxOf(0,(stage.height-height)/2)else 0})
 }else{
 val sheet=ext in listOf("xlsx","xlsm","xltx","csv","tsv","ods")
 val t=label(str,16).apply{
 setTextIsSelectable(true);textSize=(if(font!=null)28f else 16f)*zoom;setLineSpacing(dp(4).toFloat(),1f)
 typeface=font?:if(sheet||ext in listOf("json","py","js","xml","html","css","log"))Typeface.MONOSPACE else Typeface.DEFAULT
 background=card(paper);setPadding(dp(15),dp(18),dp(15),dp(18))
 }
 across.addView(t,if(sheet)-2 else stage.width.coerceAtLeast(dp(240)),-2)
 }
 }
 }
 }
 prev.setOnClickListener{if(index>0){index--;render()}}
 next.setOnClickListener{if(index+1<total){index++;render()}}
 count.setOnClickListener{if(spreadsheet&&titles.isNotEmpty())choose("Worksheets",titles){index=it;render()} else input("Go to page or sheet", (index+1).toString()){val n=it.toIntOrNull()?:0;if(n in 1..total){index=n-1;render()}}}
 control.put(prev,dp(45));control.put(count,0,-2,1f);control.put(next,dp(45))
 control.put(btn("−"){zoom=maxOf(.5f,zoom-.25f);render()},dp(46))
 control.put(btn("+"){zoom=minOf(4f,zoom+.25f);render()},dp(46))
 if(pdf)control.put(btn("◐"){inverted=!inverted;render()}.apply{contentDescription="Invert PDF colors"},dp(45))
 if(presentation)control.put(btn("Aa"){textMode=!textMode;render()}.apply{contentDescription="Toggle slide and text view"},dp(48))
 stage.addOnLayoutChangeListener{_,l,_,r,_,ol,_,orr,_->if(r-l>0&&r-l!=orr-ol&&current?.id==f.id)render()}
 }
}
