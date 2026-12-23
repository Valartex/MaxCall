package ru.maxcall;

import android.content.ContentProviderOperation;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.ContactsContract.CommonDataKinds.Photo;
import android.provider.ContactsContract.CommonDataKinds.StructuredName;
import android.provider.ContactsContract.Data;
import android.provider.ContactsContract.RawContacts;
import java.io.*;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class Contacts {
    static final ExecutorService worker = Executors.newSingleThreadExecutor();
    static final android.net.Uri people = ContactsContract.Contacts.CONTENT_URI;
    static final class Person {
        long id, phoneId;
        String name, key, number = "";
        Uri photo;
        Uri lookup() { return ContactsContract.Contacts.getLookupUri(id, key); }
        @Override public String toString() { return name; }
    }
    static ArrayList<Person> list(ContentResolver cr) {
        LinkedHashMap<Long,Person> peopleById = new LinkedHashMap<>();
        String[] fields = {"_id", "lookup", "display_name", "photo_uri"};
        try (Cursor c = cr.query(people, fields, null, null, "sort_key, _id")) {
            if (c == null) throw new IllegalStateException();
            while (c.moveToNext()) {
                Person p = new Person();
                p.id = c.getLong(0);
                p.key = c.getString(1);
                p.name = c.isNull(2) ? "Без имени" : c.getString(2);
                if (!c.isNull(3)) p.photo = Uri.parse(c.getString(3));
                peopleById.put(p.id, p);
            }
        }
        try (Cursor c = cr.query(Phone.CONTENT_URI, new String[]{"contact_id","_id",Phone.NUMBER},
                null, null, "is_super_primary DESC, is_primary DESC, _id")) {
            if (c == null) throw new IllegalStateException();
            while (c.moveToNext()) {
                Person p = peopleById.get(c.getLong(0));
                if (p != null && p.phoneId == 0 && !c.isNull(2)) {
                    p.phoneId = c.getLong(1);
                    p.number = c.getString(2);
                }
            }
        }
        return new ArrayList<>(peopleById.values());
    }

    static final class Entry {
        long raw, version, nameRow, phoneRow, photoRow;
        String name = "", number = "";
        Uri photo;
        boolean systemEditor;
    }

    static Entry read(ContentResolver cr, Uri lookup) {
        Entry e = new Entry();
        if (lookup == null) return e;
        Uri uri = ContactsContract.Contacts.lookupContact(cr, lookup);
        if (uri == null) throw new IllegalStateException();
        String[] args = {uri.getLastPathSegment()};
        try (Cursor c = cr.query(RawContacts.CONTENT_URI, new String[]{"_id","version","account_type"},
                "contact_id=? AND deleted=0", args, null)) {
            if (c == null || !c.moveToFirst()) throw new IllegalStateException();
            e.raw = c.getLong(0);
            e.version = c.getLong(1);
            e.systemEditor = c.getCount() != 1;
            if (!c.isNull(2)) {
                for (android.content.SyncAdapterType adapter : ContentResolver.getSyncAdapterTypes()) {
                    if (ContactsContract.AUTHORITY.equals(adapter.authority)
                            && c.getString(2).equals(adapter.accountType) && !adapter.supportsUploading()) {
                        e.systemEditor = true;
                    }
                }
            }
        }
        if (e.systemEditor) return e;
        try (Cursor c = cr.query(Data.CONTENT_URI, new String[]{"_id","mimetype","data1"},
                "raw_contact_id=?", new String[]{Long.toString(e.raw)}, "is_super_primary DESC, is_primary DESC, _id")) {
            if (c == null) throw new IllegalStateException();
            while (c.moveToNext()) {
                String mime = c.getString(1);
                if (StructuredName.CONTENT_ITEM_TYPE.equals(mime) && e.nameRow == 0) {
                    e.name = c.isNull(2) ? "" : c.getString(2);
                    e.nameRow = c.getLong(0);
                } else if (Phone.CONTENT_ITEM_TYPE.equals(mime) && e.phoneRow == 0) {
                    e.number = c.isNull(2) ? "" : c.getString(2);
                    e.phoneRow = c.getLong(0);
                } else if (Photo.CONTENT_ITEM_TYPE.equals(mime) && e.photoRow == 0) {
                    e.photo = Uri.withAppendedPath(uri, "photo");
                    e.photoRow = c.getLong(0);
                } else continue;
            }
        }
        return e;
    }

    static void save(ContentResolver cr, Entry e, String name, String number, byte[] photo) throws Exception {
        ArrayList<ContentProviderOperation> ops = new ArrayList<>();
        if (e.raw == 0) {
            ops.add(ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                    .withValue(RawContacts.ACCOUNT_TYPE, null).withValue(RawContacts.ACCOUNT_NAME, null).build());
        } else {
            ops.add(ContentProviderOperation.newAssertQuery(ContentUris.withAppendedId(RawContacts.CONTENT_URI,e.raw))
                    .withValue(RawContacts.VERSION,e.version).withExpectedCount(1).build());
        }
        if (!name.equals(e.name)) field(ops,e.raw,e.nameRow,StructuredName.CONTENT_ITEM_TYPE,StructuredName.DISPLAY_NAME,name);
        if (!number.equals(e.number)) field(ops,e.raw,e.phoneRow,Phone.CONTENT_ITEM_TYPE,Phone.NUMBER,number);
        if (photo != null) field(ops,e.raw,e.photoRow,Photo.CONTENT_ITEM_TYPE,Photo.PHOTO,photo);
        cr.applyBatch(ContactsContract.AUTHORITY,ops);
    }

    private static void field(ArrayList<ContentProviderOperation> ops, long raw, long row,
                              String mime, String column, Object value) {
        ContentProviderOperation.Builder op;
        if (row != 0) {
            op = ContentProviderOperation.newUpdate(ContentUris.withAppendedId(Data.CONTENT_URI,row)).withExpectedCount(1);
        } else {
            op = ContentProviderOperation.newInsert(Data.CONTENT_URI).withValue(Data.MIMETYPE,mime);
            if (raw == 0) op.withValueBackReference(Data.RAW_CONTACT_ID,0);
            else op.withValue(Data.RAW_CONTACT_ID,raw);
            if (Phone.CONTENT_ITEM_TYPE.equals(mime)) op.withValue(Phone.TYPE,Phone.TYPE_MOBILE);
        }
        ops.add(op.withValue(column,value).build());
    }

    static Bitmap bitmap(Context context, Uri uri, int size) throws IOException {
        if (uri == null) return null;
        ContentResolver cr = context.getContentResolver();
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        try (InputStream stream = cr.openInputStream(uri)) { BitmapFactory.decodeStream(stream,null,opts); }
        if (opts.outWidth <= 0 || opts.outHeight <= 0) throw new IOException();
        opts.inSampleSize = 1;
        while (Math.max(opts.outWidth,opts.outHeight) / opts.inSampleSize > size * 2) opts.inSampleSize *= 2;
        opts.inJustDecodeBounds = false;
        Bitmap source;
        try (InputStream stream = cr.openInputStream(uri)) { source = BitmapFactory.decodeStream(stream,null,opts); }
        if (source == null) throw new IOException();
        int orientation = 1;
        try (InputStream stream = cr.openInputStream(uri)) {
            orientation = new ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION,1);
        } catch (IOException ignored) {}
        Matrix m = new Matrix();
        float scale = Math.min(1f, size / (float)Math.max(source.getWidth(),source.getHeight()));
        m.setScale(scale,scale);
        if (orientation == 3 || orientation == 4) m.postRotate(180);
        if (orientation == 5 || orientation == 6) m.postRotate(90);
        if (orientation == 7 || orientation == 8) m.postRotate(270);
        if (orientation == 2 || orientation == 4 || orientation == 5 || orientation == 7) m.postScale(-1,1);
        return Bitmap.createBitmap(source,0,0,source.getWidth(),source.getHeight(),m,true);
    }
}
