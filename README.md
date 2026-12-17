# TVAI • Beta 0.6

Assistente de entretenimento em Kotlin e Jetpack Compose para Android 8 ou posterior. O telemóvel comunica pelo Wi-Fi com Android TV e Google TV. O funcionamento básico dispensa conta de IA, servidor próprio e instalação na televisão.

[Relatório técnico](RELATORIO.md) · [Alterações](CHANGELOG.md) · [Testes](verificacao-0.6/testes/) · [Ecrãs](verificacao-0.6/layout/) · [Próximas validações](BACKLOG.md)

[Métricas e privacidade](METRICAS.md) · [Matriz de compatibilidade e experiências](BACKLOG.md)

**Edição para testes.** O APK e o AAB entregues usam os identificadores de demonstração do Google. Não cobram nem permitem compras. Leia os requisitos comerciais antes de distribuir pela loja.

<img src="verificacao-0.6/layout/pt-PT-dark-home.png" alt="TVAI em português" width="300">

## Atualizar sem perder os dados

1. Abra `TVAI-0.6.apk` no telemóvel onde usa a Beta 0.5. Autorize a instalação dessa origem apenas pelo tempo necessário. Escolha **Atualizar**. Mantenha a instalação e os dados anteriores. Se o Android indicar conflito de assinatura, interrompa a instalação e compare os certificados.
2. Ligue a TV e o telemóvel à mesma rede Wi-Fi privada, sem isolamento entre clientes. O cabeçalho mostra a TV selecionada. Toque nele para mudar de TV ou emparelhar uma nova.
3. Escolha uma televisão em **Na mesma rede Wi-Fi** e introduza o PIN exibido na TV. Em caso de falha, confirme que o comando da app Google TV funciona na mesma rede e que o Android TV Remote Service está ativo. O IPv4 manual fica em **Opções avançadas**.
4. Experimente «Abre a Netflix», «Pausa» e «Mete o volume a 20». Para ditar, toque no microfone e reveja o texto antes de enviar. Para interromper, toque em Parar. Uma ação já transmitida pode ter efeito.

## Acesso sem chat

- Os seis atalhos do início dão acesso ao comando, temporizador, teclado, Google Cast, catálogo e energia. Edite a seleção no lápis junto de **Mais ferramentas**. O lápis superior começa uma conversa. Os atalhos de aplicações favoritas aparecem após a TV negociar ligações para apps.
- Em **Definições**, escolha o idioma do app, o idioma do ditado e o tema. O modo automático segue o sistema. O motor de comandos aceita frases em inglês, espanhol, português europeu ou brasileiro, francês, alemão e russo, independentemente do idioma da interface. O microfone depende do reconhecedor instalado.
- Em **Comando**, use o direcional ou abra o painel de gestos. Deslize para uma direção ou toque para pedir OK. Confirme a seleção olhando para a TV. Consulte **Energia** para saber quais os grupos de comandos anunciados pela TV. Um app instalado pode ignorar uma tecla.
- Em **Mais ferramentas → Rotinas**, dê um nome e escreva, por exemplo, «Abre Netflix, volume 15 e desliga daqui a 30 minutos». Confira a sequência interpretada antes de guardar. Toque em executar ou envie `/nome` no chat. Há um limite de dez ações por rotina e trinta rotinas. **Modo cinema** permite montar esta sequência sem escrever comandos. Para repetir a configuração guardada, use «Iniciar modo cinema».
- Em **Temporizador**, escolha uma duração ou a próxima ocorrência de uma hora local. Também pode escrever «Desliga às 23:15». Há um alarme ativo por telemóvel. Confirme o nome da TV antes de trocar de aparelho.
- **Mais ferramentas → Recomendações** e **Pesquisa por cena** aceitam descrições. Abra um cartão para ver as opções. Marque o título como visto no cartão ou nos detalhes do catálogo. Se o título desaparecer, desative a exclusão de vistos em Preferências para voltar a mostrá-lo.
- No ecrã inicial do Android, adicione o widget do TVAI. No editor das definições rápidas, adicione o mosaico TVAI. Estes atalhos abrem páginas do app, sem execução de comandos em segundo plano.

## Chat e catálogo

- **Menu → Nova conversa** abre uma conversa independente. Para retomar, pesquise no menu ou abra **Histórico**. «Escolhe um filme maneiro», «Já vi esse» e «Mete a dar» usam o título da conversa. Marque favoritos para ajustar recomendações futuras.
- **Menu → Preferências** permite escolher serviços, idiomas originais e duração. Edite os géneros e o país em **Catálogo → engrenagem**. A seleção local inclui ilustrações e alguns endereços de títulos previamente conhecidos. A disponibilidade regional requer uma fonte online.
- Para descoberta dinâmica, selecione **TMDB**, país e token de leitura Bearer da API TMDB. Toque em **Guardar e atualizar**. A chave da OpenAI é independente. Escreva «Onde posso ver Breaking Bad?» ou use **Pesquisar no TMDB** no catálogo. **Descobrir no TMDB** e **Ver mais** consultam páginas de resultados. A oferta JustWatch via TMDB separa subscrição, gratuito, anúncios, aluguer e compra. O TVAI não faz compras.
- Toque numa série encontrada no TMDB para ver **Temporadas e episódios**. Experimente «Abre o episódio em que Naruto regressa para enfrentar Pain». Confira número e título nos candidatos. Se o cartão só oferecer uma pesquisa, selecione primeiro o serviço pretendido. A existência de uma oferta não garante que o app aceite um link direto.
- A pergunta **Reproduziu o que pediu?** mede a sua avaliação local. Para rever os resultados, abra **Catálogo e memória**. O app não lê o histórico da Netflix.

## IA local e privacidade

O motor nativo processa comandos comuns offline. Em **Menu → IA local**, ative **Usar quando disponível** e toque em **Verificar compatibilidade**. Se o AICore permitir, use **Transferir modelo por AICore** em Wi-Fi e verifique outra vez após a transferência. Gemini Nano auxilia a conversa e a escolha entre candidatos. O fabricante, o Android, o idioma e o modelo instalado limitam a disponibilidade.

**Definições → Fornecedor de IA** permite escolher Local, OpenAI, Gemini ou uma API HTTPS compatível. Guarde depois de testar. Fornecedores externos podem cobrar e recebem os pedidos encaminhados, contexto recente e resultados das ferramentas. Se atualizou a app, a seleção anterior permanece. Escolha **Local** para desativar esse envio. O ditado pode usar a internet através do serviço de voz do Android. TMDB, imagens e Cast usam ligações próprias.

Conversas, preferências e credenciais usam o cofre cifrado do dispositivo. O cache SQLite privado guarda respostas de catálogo por até 24 horas de validade. Para o remover, escolha **Preferências → Limpar cache de pesquisas**. Em **Definições → Exportar diagnóstico** escolha um ficheiro local. Reveja-o antes de o partilhar.

## Teclado, transmissão e temporizador

- Toque em **+ → Escrever na TV**. Selecione primeiro um campo na TV, escreva ou cole o texto, envie e toque em Enter. Apagar envia uma tecla de retrocesso. Alguns teclados próprios ignoram o protocolo. Evite dados sensíveis.
- Em **+ → Google Cast** escolha um recetor no botão Cast. Pode ser diferente da TV do comando. Selecione fotografia, vídeo, áudio ou prévia da câmara, escolha o ficheiro e confirme **Transmitir**. Use uma rede de confiança. A cópia temporária é servida por HTTP local, até 1 GB, com endereço aleatório. Mantenha o app ativo e termine a sessão ao concluir.
- **+ → Espelhamento** abre o painel oficial do Android quando disponível. Autorize no sistema e termine pela notificação. A compatibilidade depende do equipamento.
- Em **+ → Temporizador**, permita alarmes exatos quando oferecidos. Diga «Desliga daqui a um minuto» e bloqueie o telemóvel mantendo o Wi-Fi. Reabra a página para ver o resultado. Para cancelar, diga «Cancela o temporizador». Sem permissão exata o Android pode atrasar a execução. Forçar a paragem impede o funcionamento. A TV determina se POWER entra em standby.

## Desenvolvimento

Abra no Android Studio com JDK 17 ou 21, SDK 36 e Build Tools 34/35. O wrapper Gradle requer acesso ao Google Maven e ao Maven Central na primeira utilização. Em Windows use `gradlew.bat`.

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
./gradlew :app:assembleRelease :app:bundleRelease
```

O APK de produção fica em `app/build/outputs/apk/release/`. A assinatura release usa `AITV_STORE` (caminho absoluto para keystore com alias `aitv`) e `AITV_PASSWORD`. Sem essas variáveis a release fica por assinar. Uma chave diferente não permite atualizar a beta distribuída. As chaves privadas ficam fora do projeto. Consulte [server](server/README.md) para a fonte opcional de catálogo. O módulo antigo da televisão foi removido.

O pacote da loja fica em `app/build/outputs/bundle/release/`. As sete variantes linguísticas vão no módulo base para permitir mudar de língua offline. Para testes do servidor opcional, instale os requisitos do diretório `server` num ambiente virtual e execute `python3 -m unittest -v test_server` nessa pasta.

### Preparar a edição comercial

1. Confirme licenças de catálogo, política de privacidade, segurança dos dados e requisitos de distribuição no [relatório](RELATORIO.md).
2. Configure no Play Console um produto de compra única com ID `tvai_premium`, opção de compra sem aluguer, preço e países. Configure app, faixa adaptativa e mensagens de privacidade nas consolas da Google. Teste com contas de licença e dispositivos de teste antes da distribuição.
3. Guarde no ambiente de compilação `TVAI_PLAY_PUBLIC_KEY` (RSA pública da aplicação em Base64), `TVAI_ADMOB_APP_ID`, `TVAI_BANNER_ID` e as duas variáveis de assinatura. Não publique o keystore ou os segredos. A compilação comercial exige `./gradlew -PtvaiProduction=true :app:bundleRelease`. O modo de desenvolvimento usa apenas anúncios de teste.
4. Confirme a chave de assinatura da aplicação no Play App Signing. Se a chave de distribuição for diferente da usada nas betas, as instalações diretas não aceitarão a atualização da loja.

## Fontes

This product uses the TMDB API but is not endorsed or certified by TMDB. Disponibilidade fornecida pela [JustWatch](https://www.justwatch.com/) via [TMDB](https://www.themoviedb.org/). Verifique os termos e obtenha licenças comerciais antes de monetizar. O índice `events.tsv` adapta dados da [TVmaze](https://www.tvmaze.com/api) e dos [contribuidores da Wikipédia](https://en.wikipedia.org/wiki/Category:Breaking_Bad_season_4_episodes), com termos extraídos, normalizados e agrupados por episódio. Este índice é disponibilizado sob [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). Veja [fontes e gerador](scripts/index.py).
