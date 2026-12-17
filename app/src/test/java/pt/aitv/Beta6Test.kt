package pt.aitv

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.*
import java.util.Base64
import java.util.Locale

class Beta6Test {
    init { JvmStrings.load() }
    private fun sequence(text:String) {
        val actions=Planner.plan(text)
        assertEquals(text+" → "+Voice.canonical(text),listOf("launch_app","adjust_volume","schedule_shutdown"),actions.map{it.op})
        assertEquals("-2",actions[1].arg)
        assertEquals("30",actions[2].arg)
    }
    @Test fun english() = sequence("Open Netflix and lower the volume and turn off in 30 minutes")
    @Test fun spanish() = sequence("Abre Netflix y baja el volumen y apaga la TV en 30 minutos")
    @Test fun portugal() = sequence("Abre a Netflix, baixa o volume e desliga daqui a trinta minutos")
    @Test fun brazil() = sequence("Abra a Netflix, diminua o volume e desligue em 30 minutos")
    @Test fun french() = sequence("Ouvre Netflix et baisse le volume puis éteins la TV dans 30 minutes")
    @Test fun german() = sequence("Öffne Netflix und mach leiser und schalte den Fernseher in 30 Minuten aus")
    @Test fun russian() = sequence("Открой Netflix и уменьши громкость и выключи телевизор через 30 минут")
    @Test fun power() {
        for(text in listOf("Desliga a TV","Turn off the TV","Apaga la televisión","Éteins la télé","Schalte den Fernseher aus","Выключи телевизор"))
            assertEquals(text,listOf("power_off"),Planner.plan(text).map{it.op})
        for(text in listOf("Apaga o histórico","No apagues la TV","Не выключай телевизор","Ne coupe pas la TV","TV nicht ausschalten","Don't turn off","Éteins la TV dans 0 minutes","Apaga la TV en 2000 minutos"))
            assertTrue(text,Planner.plan(text).isEmpty())
    }
    @Test fun castingRequests() {
        for(text in listOf("Muestra esta foto","Montre cette photo","Zeige das Bild","Покажи фото"))
            assertEquals(text,listOf("cast_photo"),Planner.plan(text).map {it.op})
        for(text in listOf("Reproduce este vídeo","Lis cette vidéo","Spiele das Video","Воспроизведи видео"))
            assertEquals(text,listOf("cast_video"),Planner.plan(text).map {it.op})
    }
    @Test fun stopTimer() {
        for(text in listOf("Cancel timer","Cancela el temporizador","Cancelar temporizador","Annule la minuterie","Timer abbrechen","Отмени таймер"))
            assertEquals(text,listOf("cancel_shutdown"),Planner.plan(text).map{it.op})
    }
    @Test fun keyboard() {
        for(text in listOf("Type","Escribe","Escreve","Digita","Écris","Schreib","Введи"))
            assertEquals(text,"Escreve São Paulo, Paris & Ж",Voice.canonical("$text São Paulo, Paris & Ж"))
    }
    @Test fun capabilities() {
        val state=TvState(true,true,20,40,false,features=615)
        assertTrue(state.energy && state.ime && state.links && state.keys && state.sound)
        assertFalse(state.copy(ready=false).energy)
        assertFalse(state.copy(on=null).energy)
        assertFalse(state.copy(features=2).ime)
        assertFalse(state.copy(features=4).links)
        assertFalse(state.permits(Action("set_volume","41")))
        assertTrue(state.permits(Action("set_volume","40")))
        assertEquals(Button.LEFT,gesture(-100f,20f))
        assertEquals(Button.DOWN,gesture(30f,75f))
    }
    @Test fun routines() {
        assertEquals(3,routine("Abre Netflix, volume 15, desliga daqui a 30 minutos").size)
        for(text in listOf("Comprar filme","Reset","OK","Volume 201",List(12){"pausa"}.joinToString(", ")))
            assertTrue(text,routine(text).isEmpty())
    }
    @Test fun ads() {
        for(state in Access.entries) {
            assertFalse(Purchases.mayRequest(state,false,true))
            assertFalse(Purchases.mayRequest(state,true,false))
            assertEquals(state==Access.FREE,Purchases.mayRequest(state,true,true))
        }
        assertEquals(Access.OFFLINE_PREMIUM,Purchases.afterQuery(false,true,false,false,false))
        assertEquals(Access.OFFLINE,Purchases.afterQuery(false,false,false,false,false))
        assertEquals(Access.FREE,Purchases.afterQuery(true,true,false,false,false))
        assertEquals(Access.PREMIUM,Purchases.afterQuery(true,false,true,false,false))
        assertEquals(Access.PENDING,Purchases.afterQuery(true,false,false,true,false))
        assertEquals(Access.INVALID,Purchases.afterQuery(true,false,false,false,true))
    }
    @Test fun timeOfDay() {
        for(text in listOf("Desliga às 23:15","Desligue a TV às 23:15","Turn off at 23:15","Apaga la TV a las 23:15","Éteins la TV à 23:15","TV um 23:15 ausschalten","Выключи телевизор в 23:15"))
            assertEquals(text,"23:15",ClockAlarm.time(text))
        for(text in listOf("Desliga às 30:00","Não desligues às 23:00","TV um 10:11","Desliga às 23:60")) assertNull(ClockAlarm.time(text))
        val time=java.time.ZonedDateTime.parse("2026-03-03T22:15:00Z")
        assertEquals(time.toInstant().toEpochMilli()+3600000,ClockAlarm.next("23:15",time))
        assertEquals(time.toInstant().toEpochMilli()+7200000,ClockAlarm.next("00:15",time))
    }
    @Test fun shortcutsCannotExecuteCommands() {
        assertNull(QuickAccess.page("pt.aitv.assistant.open.POWER"))
        assertNull(QuickAccess.page("power_off"))
        assertEquals(Page.REMOTE,QuickAccess.page("pt.aitv.assistant.open.REMOTE"))
        assertEquals(Page.TIMER,QuickAccess.page("pt.aitv.assistant.open.TIMER"))
    }
    @Test fun locales() {
        for(id in Language.choices) assertEquals(id,Language.resolve(Locale.forLanguageTag(id)))
        assertEquals("en",Language.resolve(Locale.JAPAN))
        assertEquals("pt-PT",Language.resolve(Locale.forLanguageTag("pt-AO")))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class CommerceTest {
    @Test fun suggestions() {
        val ctx=androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        for(locale in Language.choices) {
            Language.set(ctx,locale)
            assertEquals(locale,listOf("launch_app"),Planner.plan(tr(R.string.msg_abre_a_netflix_91)).map {it.op})
            assertEquals(locale,listOf(Action("schedule_shutdown","30")),Planner.plan(tr(R.string.msg_desliga_daqui_a_30_minutos_96)))
            val movie=tr(R.string.msg_escolhe_um_filme_para_mim_93)
            assertTrue(locale+" "+movie,Planner.plan(movie).any {it.op=="recommend_movie"})
            assertEquals(ctx.packageName,QuickAccess.views(ctx).getPackage())
        }
    }
    @Test fun shortcutsPersist() {
        val state=Shortcuts(home=listOf(Page.TOUCH,Page.POWER),saved=mapOf("Filmes" to "Abre Netflix"))
        assertEquals(state,Shortcuts.read(state.encode()))
        assertEquals(Shortcuts(),Shortcuts.read("invalid"))
    }
    @Test fun signedReceipts() {
        val pair=KeyPairGenerator.getInstance("RSA").apply{initialize(2048)}.generateKeyPair()
        val key=Base64.getEncoder().encodeToString(pair.public.encoded)
        val data="""{"packageName":"pt.aitv.assistant","purchaseToken":"a","productId":"tvai_premium","purchaseState":0}"""
        fun sign(value:String)=Base64.getEncoder().encodeToString(Signature.getInstance("SHA1withRSA").apply{
            initSign(pair.private);update(value.toByteArray())
        }.sign())
        val signature=sign(data)
        assertTrue(Purchases.valid(data,signature,key,"pt.aitv.assistant","a"))
        assertFalse(Purchases.valid(data,signature,key,"pt.aitv.assistant","b"))
        assertFalse(Purchases.valid(data,signature,key,"other","a"))
        assertFalse(Purchases.valid(data+" ",signature,key,"pt.aitv.assistant","a"))
        for(changed in listOf(data.replace(":0",":4"),data.replace(PRODUCT,"invalid")))
            assertFalse(Purchases.valid(changed,sign(changed),key,"pt.aitv.assistant","a"))
    }
}
