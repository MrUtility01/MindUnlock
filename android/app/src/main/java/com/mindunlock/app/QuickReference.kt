package com.mindunlock.app

import java.util.Locale

internal data class ReferenceCard(val id: String, val group: String, val title: String, val shell: String, val command: String, val verification: String, val caution: String, val source: String)
internal object QuickReference {
    val cards = listOf(
    ReferenceCard("ipconfig", "شبکه ویندوز", "مشاهده پیکربندی شبکه", "CMD", "ipconfig /all", "رابط فعال، DHCP، DNS و Gateway را با طرح شبکه تطبیق بده.", "آدرس 169.254.x.x می‌تواند نشانه عدم دریافت DHCP باشد، نه تشخیص قطعی.", "https://learn.microsoft.com/en-us/windows-server/administration/windows-commands/ipconfig"),
    ReferenceCard("netstat", "شبکه ویندوز", "اتصال و پورت محلی", "CMD", "netstat -ano", "ستون Local Address و State و PID را بررسی کن؛ PID را با Task Manager تطبیق بده.", "LISTENING به معنای دسترسی از شبکه یا سلامت سرویس نیست.", "https://learn.microsoft.com/windows-server/administration/windows-commands/netstat"),
    ReferenceCard("tracert", "شبکه ویندوز", "مسیر تا میزبان مجاز", "CMD", "tracert -d 192.0.2.10", "آدرس مستنداتی را با مقصد مجاز جایگزین کن. مقایسه مسیر و تأخیر چند نمونه.", "ستاره به تنهایی قطعی لینک نیست؛ ICMP ممکن است فیلتر شود.", "https://learn.microsoft.com/en-us/windows-server/administration/windows-commands/tracert"),
    ReferenceCard("dns", "شبکه ویندوز", "بررسی DNS", "CMD", "nslookup example.com", "Server، Address و پاسخ A/AAAA را بررسی کن؛ برای شبکه داخلی نام واقعی را جایگزین کن.", "پاسخ DNS به معنای دسترسی TCP نیست.", "https://learn.microsoft.com/en-us/windows-server/administration/windows-commands/nslookup"),
    ReferenceCard("route", "شبکه ویندوز", "جدول مسیریابی", "CMD", "route print", "شبکه مقصد، netmask، gateway و metric را با رابط فعال تطبیق بده.", "این دستور فقط نمایش است؛ route add/delete خارج از این کارت است.", "https://learn.microsoft.com/en-us/windows-server/administration/windows-commands/route_ws2008"),
    ReferenceCard("sfc", "ویندوز", "بررسی فایل‌های محافظت‌شده", "CMD Administrator", "sfc /verifyonly", "خروجی بررسی و CBS.log را مطالعه کن.", "تعمیر نمی‌کند؛ ممکن است زمان و I/O قابل توجه داشته باشد.", "https://learn.microsoft.com/windows-server/administration/windows-commands/sfc"),
    ReferenceCard("events", "ویندوز", "آخرین رخدادهای Application", "PowerShell", "Get-WinEvent -LogName Application -MaxEvents 30", "زمان، ProviderName، Id و Message را کنار زمان خرابی مقایسه کن.", "رخداد نزدیک زمانی علت قطعی نیست؛ داده گزارش ممکن است خصوصی باشد.", "https://learn.microsoft.com/en-us/powershell/module/microsoft.powershell.diagnostics/get-winevent?view=powershell-5.1"),
    ReferenceCard("hang", "ویندوز", "رخدادهای هنگ و کرش برنامه", "PowerShell", "Get-WinEvent -FilterHashtable @{LogName='Application';Id=1000,1002} -MaxEvents 20", "نام Provider و برنامه را تطبیق بده؛ سپس شواهد شبکه و دیسک را بررسی کن.", "ممکن است رخدادی موجود نباشد؛ شناسه به‌تنهایی کافی نیست.", "https://learn.microsoft.com/en-us/powershell/module/microsoft.powershell.diagnostics/get-winevent?view=powershell-5.1"),
    ReferenceCard("smb", "SMB", "نسخه و اتصال SMB کلاینت", "PowerShell (Windows دارای SmbShare)", "Get-SmbConnection", "ServerName، ShareName و Dialect را بررسی کن.", "اطلاعات نشست حساس است؛ خروجی خالی می‌تواند یعنی اتصال فعالی نیست.", "https://learn.microsoft.com/en-us/powershell/module/smbshare/get-smbconnection"),
    ReferenceCard("tcp", "SMB", "تست TCP سرویس اشتراک", "PowerShell (NetTCPIP)", "Test-NetConnection 192.0.2.10 -Port 445", "مقصد نمونه را با سرور مجاز جایگزین کن؛ TcpTestSucceeded را بخوان.", "موفقیت فقط اتصال TCP را اثبات می‌کند؛ احراز هویت و SMB جدا هستند.", "https://learn.microsoft.com/en-us/powershell/module/nettcpip/test-netconnection"),
    ReferenceCard("spooler", "چاپگر", "وضعیت سرویس چاپ", "PowerShell", "Get-Service -Name Spooler", "Status را بررسی کن؛ در خطای چاپ ابتدا صف و رخدادهای سرویس را ببین.", "توقف یا راه‌اندازی مجدد خودکار انجام نمی‌شود.", "https://learn.microsoft.com/en-us/powershell/module/microsoft.powershell.management/get-service"),
    ReferenceCard("printer", "چاپگر", "فهرست چاپگرها", "PowerShell (PrintManagement)", "Get-Printer", "نام و PortName چاپگر را با چاپگر موردنظر تطبیق بده.", "ماژول ممکن است روی همه نسخه‌ها نصب نباشد.", "https://learn.microsoft.com/en-us/powershell/module/printmanagement/get-printer"),
    ReferenceCard("volume", "ویندوز", "فضای آزاد دیسک", "PowerShell (Storage)", "Get-Volume | Select-Object DriveLetter,Size,SizeRemaining", "SizeRemaining را برای درایو برنامه و TEMP جدا بررسی کن.", "حجم به بایت است؛ هیچ فایلی حذف نمی‌شود.", "https://learn.microsoft.com/en-us/powershell/module/storage/get-volume"),
    ReferenceCard("linux-ip", "لینوکس", "آدرس‌های رابط", "Linux shell (iproute2)", "ip -br address", "رابط UP و IP/prefix را با طرح شبکه مقایسه کن.", "وجود IP تضمین دسترسی به مقصد نیست.", "https://man7.org/linux/man-pages/man8/ip-address.8.html"),
    ReferenceCard("linux-route", "لینوکس", "جدول route", "Linux shell (iproute2)", "ip route show", "مسیر default و شبکه‌های متصل را بررسی کن.", "policy routing ممکن است جدول دیگری را انتخاب کند.", "https://man7.org/linux/man-pages/man8/ip-route.8.html"),
    ReferenceCard("linux-ss", "لینوکس", "پورت‌های TCP شنونده", "Linux shell (iproute2)", "ss -lnt", "آدرس bind و شماره پورت را بررسی کن.", "bind به loopback دسترسی از شبکه را محدود می‌کند؛ فایروال جداست.", "https://man7.org/linux/man-pages/man8/ss.8.html"),
    ReferenceCard("linux-journal", "لینوکس", "هشدارهای بوت فعلی", "Linux systemd", "journalctl -b -p warning -n 50 --no-pager", "زمان و unit رخداد را با علامت خرابی تطبیق بده.", "دسترسی لاگ ممکن است محدود باشد؛ خروجی را عمومی نکن.", "https://man7.org/linux/man-pages/man1/journalctl.1.html"),
    ReferenceCard("linux-failed", "لینوکس", "سرویس‌های ناموفق", "Linux systemd", "systemctl --failed --no-pager", "نام unit و وضعیت failed را بررسی کن؛ سپس journal همان unit.", "عدم وجود failed سلامت کامل برنامه را تضمین نمی‌کند.", "https://www.man7.org/linux/man-pages/man1/systemctl.1.html")
    )
    fun normalize(value: String) = value.lowercase(Locale.ROOT).replace('ي','ی').replace('ك','ک').replace('\u200c',' ').trim().replace(Regex("\\s+"), " ")
    fun search(query: String, group: String): List<ReferenceCard> {
        val terms = normalize(query).split(' ').filter { it.isNotBlank() }
        return cards.filter { card ->
            (group.isEmpty() || card.group == group) &&
                terms.all { term -> term in normalize(listOf(card.title, card.group, card.shell, card.command, card.verification, card.caution).joinToString(" ")) }
        }
    }
}
