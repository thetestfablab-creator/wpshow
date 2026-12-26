# Set Waypoint (Fabric 26.4)

## Build บน GitHub
1. สร้าง repository ใหม่ แล้ว Upload files ทั้งหมดในโฟลเดอร์นี้ (รวม .github)
2. ไปแท็บ Actions รอจนขึ้นเครื่องหมายถูก
3. โหลด Artifacts ชื่อ setwp-mod แตก zip จะได้ .jar

## ใช้งาน
ต้องมี Fabric Loader + Fabric API แล้ววาง .jar ในโฟลเดอร์ mods

- /set <ชื่อ>    บันทึกจุดที่ยืนอยู่ (ชื่อซ้ำ = ย้ายจุด)
- /wp            ดูรายการ
- /wp del <ชื่อ>  ลบ
