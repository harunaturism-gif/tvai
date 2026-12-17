package pt.aitv

import android.app.Activity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.android.billingclient.api.*
import com.android.billingclient.api.BillingClient.BillingResponseCode as Code
import com.google.android.gms.ads.*
import com.google.android.ump.*
import org.json.JSONObject
import java.security.*
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

internal const val PRODUCT="tvai_premium"
internal enum class Access { CHECKING, FREE, PREMIUM, OFFLINE_PREMIUM, OFFLINE, PENDING, INVALID }

internal object Purchases {
    fun afterQuery(success:Boolean,cached:Boolean,verified:Boolean,pending:Boolean,invalid:Boolean)=when {
        !success -> if(cached) Access.OFFLINE_PREMIUM else Access.OFFLINE
        verified -> Access.PREMIUM
        invalid -> Access.INVALID
        pending -> Access.PENDING
        else -> Access.FREE
    }
    fun mayRequest(access:Access,consent:Boolean,initialized:Boolean)=
        access==Access.FREE && consent && initialized
    fun valid(data:String,signature:String,key:String,packageName:String,token:String):Boolean=runCatching {
        require(key.isNotBlank() && token.isNotBlank())
        val rsa=KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(key)))
        // Play Billing signs the original receipt using its licensing public-key scheme.
        val verifier=Signature.getInstance("SHA1withRSA")
        verifier.initVerify(rsa)
        verifier.update(data.toByteArray(Charsets.UTF_8))
        check(verifier.verify(Base64.getDecoder().decode(signature)))
        val receipt=JSONObject(data)
        receipt.getString("packageName")==packageName && receipt.getString("productId")==PRODUCT &&
            receipt.getString("purchaseToken")==token && receipt.getInt("purchaseState")==0
    }.getOrDefault(false)
}

/** The Play account is authoritative. A failed query must never revoke cached Premium. */
internal class Commerce(private val activity:Activity):BillingClientStateListener {
    private val vault=Vault(activity)
    private var cached=vault.get("adFree")=="yes"
    var access by mutableStateOf(Access.CHECKING)
        private set
    var description by mutableIntStateOf(0)
    var product by mutableStateOf<ProductDetails?>(null)
    var privacyNeeded by mutableStateOf(false)
    private var consent by mutableStateOf(false)
    private var adsInitialized by mutableStateOf(false)
    private var consentStarted=false
    private var connecting=false
    private var generation=0
    private var closed=false
    private val info by lazy { UserMessagingPlatform.getConsentInformation(activity) }
    private val client by lazy {
        BillingClient.newBuilder(activity.applicationContext)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .setListener { reply, _ ->
                if(!closed) when(reply.responseCode) {
                    Code.OK, Code.ITEM_ALREADY_OWNED -> refresh()
                    Code.USER_CANCELED -> {description=R.string.msg_compra_cancelada_672;refresh(false)}
                    else -> {description=R.string.msg_nao_foi_possivel_verificar_a_compra_671;refresh(false)}
                }
            }.build()
    }
    val bannerAllowed get()= !closed && Purchases.mayRequest(access,consent,adsInitialized)
    fun refresh(reset:Boolean=true) {
        if(closed || connecting) return
        if(reset) description=0
        if(!BuildConfig.PRODUCTION) {
            access=if(cached) Access.OFFLINE_PREMIUM else Access.FREE
            if(!cached) consentFlow()
            return
        }
        access=Access.CHECKING
        if(client.isReady) query() else {
            connecting=true
            runCatching {client.startConnection(this)}.onFailure {offline()}
        }
    }
    private fun offline(){
        generation++
        connecting=false
        access=Purchases.afterQuery(false,cached,false,false,false)
    }
    override fun onBillingServiceDisconnected() { if(!closed) offline() }
    override fun onBillingSetupFinished(result:BillingResult) {
        if(closed) return
        connecting=false
        if(result.responseCode==Code.OK) query() else offline()
    }
    private fun query(){
        val seq=++generation
        val type=BillingClient.ProductType.INAPP
        val params=QueryPurchasesParams.newBuilder().setProductType(type).build()
        client.queryPurchasesAsync(params){ status,receipts ->
            if(closed || seq!=generation) return@queryPurchasesAsync
            if(status.responseCode!=Code.OK) {offline();return@queryPurchasesAsync}
            val mine=receipts.filter { PRODUCT in it.products }
            val pending=mine.any { it.purchaseState==Purchase.PurchaseState.PENDING }
            val paid=mine.firstOrNull {
                it.purchaseState==Purchase.PurchaseState.PURCHASED &&
                    Purchases.valid(it.originalJson,it.signature,BuildConfig.PLAY_KEY,activity.packageName,it.purchaseToken)
            }
            access=Purchases.afterQuery(true,cached,paid!=null,pending,mine.isNotEmpty() && !pending)
            if(access==Access.PREMIUM || access==Access.FREE) {
                cached=access==Access.PREMIUM
                runCatching {vault.put("adFree",if(cached)"yes" else "")}
            }
            if(paid!=null && !paid.isAcknowledged) {
                client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(paid.purchaseToken).build()) {
                    if(!closed && it.responseCode!=Code.OK) description=R.string.msg_nao_foi_possivel_verificar_a_compra_671
                }
            }
            if(access==Access.FREE) {
                consentFlow()
                val single=QueryProductDetailsParams.Product.newBuilder().setProductId(PRODUCT).setProductType(type).build()
                val request=QueryProductDetailsParams.newBuilder().setProductList(listOf(single)).build()
                product=null
                client.queryProductDetailsAsync(request){ response,details ->
                    if(!closed && seq==generation) {
                        product=details.productDetailsList.singleOrNull { it.productId==PRODUCT }
                        if(response.responseCode!=Code.OK || product==null) description=R.string.msg_servico_indisponivel_679
                    }
                }
            }
        }
    }
    fun purchase(){
        if(closed || !BuildConfig.PRODUCTION || access!=Access.FREE) return
        val item=product ?: return
        val offer=item.oneTimePurchaseOfferDetailsList?.firstOrNull { it.rentalDetails==null } ?: return
        val parameters=BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(item)
            .apply {offer.offerToken?.let {setOfferToken(it)}}.build()
        val flow=BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(parameters)).build()
        access=Access.CHECKING
        if(client.launchBillingFlow(activity,flow).responseCode!=Code.OK){description=R.string.msg_nao_foi_possivel_verificar_a_compra_671;refresh(false)}
    }
    private fun consentFlow(){
        if(consentStarted || closed || access!=Access.FREE) return
        consentStarted=true
        consent=false
        info.requestConsentInfoUpdate(activity,ConsentRequestParameters.Builder().build(),{
            if(!closed && access==Access.FREE) UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity){
                if(it==null) updateConsent() else consentStarted=false
            } else consentStarted=false
        },{consentStarted=false})
    }
    fun privacy(){
        consent=false
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { if(it==null) updateConsent() }
    }
    private fun updateConsent(){
        if(closed) return
        privacyNeeded=info.privacyOptionsRequirementStatus==ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        consent=info.canRequestAds()
        if(consent && access==Access.FREE && !adsInitialized) {
            MobileAds.initialize(activity.applicationContext){if(!closed) adsInitialized=true}
        }
    }
    fun close(){ closed=true;generation++;if(BuildConfig.PRODUCTION) client.endConnection() }
}

@Composable internal fun Premium(store:Commerce?) {
    val access=store?.access ?: Access.FREE
    SheetColumn {
        Section(tr(R.string.free_plan)+" · "+tr(R.string.msg_publicidade_662))
        Hint(tr(R.string.msg_todas_as_funcionalidades_estao_dispo_666))
        HorizontalDivider(color=edge)
        Section(tr(R.string.premium_plan)+" · "+tr(R.string.msg_sem_anuncios_663))
        Hint(tr(R.string.msg_remova_os_anuncios_com_um_pagamento_667))
        Text(when(access){
            Access.PREMIUM->tr(R.string.msg_compra_confirmada_675)
            Access.PENDING->tr(R.string.msg_compra_pendente_aguarde_a_confirmaca_670)
            Access.OFFLINE_PREMIUM->tr(R.string.msg_ultima_verificacao_guardada_sem_liga_676)
            Access.OFFLINE->tr(R.string.msg_sem_ligacao_a_loja_tente_novamente_712)
            Access.INVALID->tr(R.string.msg_nao_foi_possivel_verificar_a_compra_671)
            Access.CHECKING->tr(R.string.msg_a_verificar_compras_669)
            Access.FREE->tr(R.string.msg_compra_unica_665)
        },color=if(access==Access.PREMIUM) mint else lilac)
        if(!BuildConfig.PRODUCTION) { Hint(tr(R.string.msg_pagamento_indisponivel_nesta_compila_673));Hint(tr(R.string.msg_esta_versao_usa_apenas_anuncios_de_t_678)) }
        val offer=store?.product?.oneTimePurchaseOfferDetailsList?.firstOrNull { it.rentalDetails==null }
        if(access==Access.FREE && offer!=null) Primary(tr(R.string.msg_compra_unica_665)+" · "+offer.formattedPrice){store.purchase()}
        if(BuildConfig.PRODUCTION) OutlinedButton(onClick={store?.refresh()},enabled=access!=Access.CHECKING){Text(tr(R.string.msg_restaurar_compras_664))}
        store?.description?.takeIf{it!=0}?.let {Hint(tr(it))}
        HorizontalDivider(color=edge)
        Section(tr(R.string.msg_informacoes_de_privacidade_726))
        Hint(tr(R.string.msg_a_publicidade_so_e_carregada_apos_ve_727))
        if(store?.privacyNeeded==true) OutlinedButton(onClick=store::privacy){Text(tr(R.string.msg_opcoes_de_privacidade_668))}
    }
}

@Composable internal fun HistoryBanner(store:Commerce?) {
    if(store?.bannerAllowed!=true) return
    val ctx=LocalContext.current
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top=24.dp,bottom=12.dp)) {
        val width=maxWidth.value.toInt()
        if(width>=300 && store.bannerAllowed) {
            val view=remember(width,ctx) { AdView(ctx).apply {
                adUnitId=BuildConfig.BANNER_ID
                setAdSize(AdSize.getLargeAnchoredAdaptiveBannerAdSize(ctx,width))
            } }
            DisposableEffect(view){
                if(store.bannerAllowed) view.loadAd(AdRequest.Builder().build())
                onDispose { view.destroy() }
            }
            key(view){AndroidView(factory={view},modifier=Modifier.fillMaxWidth())}
        }
    }
}
