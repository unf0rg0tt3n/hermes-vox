package com.dkict.hermesvox
import java.io.BufferedReader
object SseReader {
 fun read(reader: BufferedReader, emit: (String,String)->Unit) {
  var event = "message"
  val data = mutableListOf<String>()
  fun flush() { if (data.isNotEmpty()) emit(event, data.joinToString("\n")); data.clear(); event = "message" }
  while (true) {
   val line = reader.readLine() ?: break
   when {
    line.isEmpty() -> flush()
    line.startsWith("event:") -> event = line.substring(6).removePrefix(" ")
    line.startsWith("data:") -> data.add(line.substring(5).removePrefix(" "))
   }
  }
  flush()
 }
}
