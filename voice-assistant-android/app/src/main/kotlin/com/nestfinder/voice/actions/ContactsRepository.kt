package com.nestfinder.voice.actions

import android.content.Context
import android.provider.ContactsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads phone numbers from the Contacts provider. Caller must hold READ_CONTACTS. */
class ContactsRepository(private val context: Context) {

    suspend fun loadEntries(): List<ContactEntry> = withContext(Dispatchers.IO) {
        val out = ArrayList<ContactEntry>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.TYPE,
            ContactsContract.CommonDataKinds.Phone.LABEL,
        )
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI, projection, null, null, null,
        )?.use { c ->
            val iId = c.getColumnIndexOrThrow(projection[0])
            val iName = c.getColumnIndexOrThrow(projection[1])
            val iNum = c.getColumnIndexOrThrow(projection[2])
            val iType = c.getColumnIndexOrThrow(projection[3])
            val iLabel = c.getColumnIndexOrThrow(projection[4])
            while (c.moveToNext()) {
                val name = c.getString(iName) ?: continue
                val number = c.getString(iNum) ?: continue
                val type = ContactsContract.CommonDataKinds.Phone
                    .getTypeLabel(context.resources, c.getInt(iType), c.getString(iLabel))?.toString()
                out += ContactEntry(c.getLong(iId), name, number, type)
            }
        }
        out
    }
}
