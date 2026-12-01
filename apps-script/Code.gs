/**
 * 🧕 بيت العبايات — كود الشيت (Google Apps Script)
 * حطه في: الشيت ← Extensions ← Apps Script ← امسح اللي موجود والصق ده ← Save
 * بعدين: Deploy ← New deployment ← Web app ← Execute as: Me ← Who has access: Anyone ← Deploy
 * بعد أي تعديل: Deploy ← Manage deployments ← ✏️ ← Version: New version ← Deploy (نفس الرابط)
 */
const SCRIPT_V = 3;
const TOKEN = '';            // لو عايز كلمة سر بسيطة اكتبها هنا وفي إعدادات التطبيق
const PHOTOS = 'بيت العبايات - صور';

// كل تاب: [الاسم في الشيت, الأعمدة (key|عنوان عربي)]
const TABS = {
  models:    ['الموديلات', 'id|كود,name|الموديل,cat|النوع,colors|الألوان,sizes|المقاسات,buy|سعر الشراء,sell|سعر البيع,minQty|أقل كمية,photo|الصورة,note|ملاحظات,active|شغال,collection|الكولكشن,supId|كود المورد'],
  customers: ['الزبونات',  'id|كود,name|الاسم,phone|الموبايل,address|العنوان,note|ملاحظات,created|تاريخ الإضافة,area|المنطقة,oldBal|رصيد قديم'],
  suppliers: ['الموردين',  'id|كود,name|الاسم,phone|الموبايل,note|ملاحظات,oldBal|رصيد قديم'],
  orders:    ['الطلبات',   'id|كود,date|التاريخ,no|رقم الطلب,custId|كود الزبونة,custName|الزبونة,phone|الموبايل,address|العنوان,items|الأصناف,subtotal|الإجمالي,discount|الخصم,ship|الشحن,total|المطلوب,paid|المدفوع,status|الحالة,channel|جاي منين,courier|المندوب,note|ملاحظات,area|المنطقة,payType|نوع البيع,payMethod|المقدم اتدفع بـ'],
  purchases: ['المشتريات', 'id|كود,date|التاريخ,supId|كود المورد,supName|المورد,items|الأصناف,total|الإجمالي,paid|المدفوع,note|ملاحظات'],
  collections: ['دفعات الزبونات', 'id|كود,date|التاريخ,custId|كود الزبونة,name|الزبونة,amount|المبلغ,method|الطريقة,ref|رقم العملية,photo|صورة التحويل,note|ملاحظات'],
  payments:  ['دفعات الموردين', 'id|كود,date|التاريخ,supId|كود المورد,name|المورد,amount|المبلغ,note|ملاحظات'],
  expenses:  ['المصاريف',  'id|كود,date|التاريخ,cat|البند,amount|المبلغ,note|ملاحظات'],
  adjust:    ['الجرد',     'id|كود,date|التاريخ,modelId|كود الموديل,name|الموديل,color|اللون,size|المقاس,qty|الكمية,reason|السبب'],
  settings:  ['الإعدادات', 'id|المفتاح,value|القيمة']
};
const JSON_COLS = ['items', 'value'];

function out(o) { return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON); }
function doGet() { setup_(); DriveApp.getRootFolder(); return out({ ok: true, app: 'beit-elabayat' }); }

function doPost(e) {
  const lock = LockService.getScriptLock();
  try {
    lock.waitLock(20000);
    const b = JSON.parse(e.postData.contents);
    if (TOKEN && b.token !== TOKEN) return out({ ok: false, error: 'كلمة السر غلط' });
    setup_();
    switch (b.action) {
      case 'ping': return out({ ok: true, v: SCRIPT_V });
      case 'load': return out(load_());
      case 'add': return out(add_(b.sheet, b.record));
      case 'update': return out(update_(b.sheet, b.record));
      case 'delete': return out(del_(b.sheet, b.id));
      case 'upload': return out(upload_(b));
      default: return out({ ok: false, error: 'unknown action' });
    }
  } catch (err) {
    return out({ ok: false, error: String(err && err.message || err) });
  } finally {
    try { lock.releaseLock(); } catch (x) {}
  }
}

function cols_(k) { return TABS[k][1].split(',').map(function (c) { return c.split('|'); }); }
function sh_(k) {
  if (!TABS[k]) throw new Error('تاب مش معروف: ' + k);
  return SpreadsheetApp.getActive().getSheetByName(TABS[k][0]);
}
function setup_() {
  const ss = SpreadsheetApp.getActive();
  Object.keys(TABS).forEach(function (k) {
    const h = cols_(k).map(function (c) { return c[1]; });
    const old = ss.getSheetByName(TABS[k][0]);
    if (old) {   // أعمدة جديدة اتضافت في إصدار أحدث
      if (old.getLastColumn() < h.length) old.getRange(1, 1, 1, h.length).setValues([h]).setFontWeight('bold').setBackground('#a3e635');
      return;
    }
    const s = ss.insertSheet(TABS[k][0]);
    s.getRange(1, 1, 1, h.length).setValues([h]).setFontWeight('bold').setBackground('#a3e635');
    s.setFrozenRows(1);
    s.setRightToLeft(true);
  });
}
function cell_(key, v) {
  if (v === null || v === undefined) return '';
  if (JSON_COLS.indexOf(key) > -1 && typeof v !== 'string') v = JSON.stringify(v);
  if (typeof v === 'number' || typeof v === 'boolean') return v;
  v = String(v);
  return v === '' ? '' : "'" + v;   // نص ثابت (الأرقام اللي بتبدأ بصفر تفضل زي ما هي)
}
function row_(k, r) { return cols_(k).map(function (c) { return cell_(c[0], r[c[0]]); }); }
function findRow_(s, id) {
  const last = s.getLastRow();
  if (last < 2) return -1;
  const ids = s.getRange(2, 1, last - 1, 1).getDisplayValues();
  for (var i = ids.length - 1; i >= 0; i--) if (ids[i][0] === String(id)) return i + 2;
  return -1;
}
function load_() {
  const res = { ok: true, v: SCRIPT_V };
  Object.keys(TABS).forEach(function (k) {
    const s = sh_(k), c = cols_(k), last = s.getLastRow();
    res[k] = [];
    if (last < 2) return;
    const vals = s.getRange(2, 1, last - 1, c.length).getValues();
    vals.forEach(function (v) {
      if (v[0] === '' || v[0] === null) return;
      const o = {};
      c.forEach(function (cc, i) {
        var x = v[i];
        if (x instanceof Date) x = Utilities.formatDate(x, Session.getScriptTimeZone(), 'yyyy-MM-dd');
        if (JSON_COLS.indexOf(cc[0]) > -1 && typeof x === 'string' && /^[\[{]/.test(x)) { try { x = JSON.parse(x); } catch (e) {} }
        o[cc[0]] = x;
      });
      o.id = String(o.id);
      res[k].push(o);
    });
  });
  return res;
}
function add_(k, r) {
  const s = sh_(k);
  if (findRow_(s, r.id) > -1) return update_(k, r);
  s.appendRow(row_(k, r));
  return { ok: true };
}
function update_(k, r) {
  const s = sh_(k), i = findRow_(s, r.id);
  if (i < 0) { s.appendRow(row_(k, r)); return { ok: true }; }
  const c = cols_(k), old = s.getRange(i, 1, 1, c.length).getValues()[0];
  s.getRange(i, 1, 1, c.length).setValues([c.map(function (cc, j) {
    if (cc[0] in r) return cell_(cc[0], r[cc[0]]);
    return old[j] instanceof Date ? old[j] : cell_(cc[0], old[j]);
  })]);
  return { ok: true };
}
function del_(k, id) {
  const s = sh_(k), i = findRow_(s, id);
  if (i > 0) s.deleteRow(i);
  return { ok: true };
}
function upload_(b) {
  const it = DriveApp.getFoldersByName(PHOTOS);
  const f = it.hasNext() ? it.next() : DriveApp.createFolder(PHOTOS);
  const blob = Utilities.newBlob(Utilities.base64Decode(b.data), b.mime || 'image/jpeg', b.name || ('photo_' + Date.now() + '.jpg'));
  const file = f.createFile(blob);
  file.setSharing(DriveApp.Access.ANYONE_WITH_LINK, DriveApp.Permission.VIEW);
  return { ok: true, id: file.getId(), url: 'https://drive.google.com/thumbnail?id=' + file.getId() + '&sz=w800' };
}
