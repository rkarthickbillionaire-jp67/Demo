import jp.ichan.folio.*
import java.io.File
fun main(){
 for(ext in listOf("pptx","xlsx","docx","pdf")){
 val f=File("build/sample.$ext")
 check(detect(f,"unknown")=="unknown.$ext")
 if(ext!="pdf")Office(f,ext).use{ o->
 val p=o.read(0)
 when(ext){
 "docx"->{check(p.parts.any{it.text.contains("தமிழ் & English")});check(p.parts.any{it.picture!=""});check(p.parts.any{it.text=="Table value"})}
 "pptx"->{check(o.pages.size==2);check(p.parts.first().text=="Second");check(p.parts.any{it.picture!=""&&it.w>0});check(o.read(1).parts.first().text=="First")}
 "xlsx"->{check(o.labels==listOf("Data","Notes"));check(p.rows[5]?.get(2)=="தமிழ்");check(p.rows[5]?.get(4)=="42");check(p.rows[7]?.get(1)=="=SUM(D5:D6)");check(o.read(1).rows[1]?.get(1)=="Hello")}
 }
 }
 println("$ext passed")
 }
}
