# AI TV Assistant · Beta 0.4

[Backlog do TVAI · Onde assistir com JustWatch e TMDB](BACKLOG.md)

Aplicação Android para telemóvel em Kotlin e Jetpack Compose. A TV não precisa de computador ou de root. Nas novas instalações, o modo local vem selecionado. Os ficheiros APK são aplicações Android e devem ser abertos no respetivo dispositivo.

## Atualizar para a Beta 0.4

Abra **AI-TV-Assistant-0.4.apk** no telemóvel e escolha **Atualizar**. Não desinstale a versão anterior. A 0.4 usa o mesmo pacote e certificado de distribuição das versões 0.1.2 e 0.3. Não precisa de instalar ou atualizar nada na TV.

### Ativar o catálogo

Abra **Catálogo → engrenagem** ou **Definições → Catálogo e memória**. A origem escolhida nesta página é independente da IA. A chave da OpenAI não dá acesso aos dados do TMDB. Nunca cole chaves no chat.

| Opção | Como configurar | Alcance |
|---|---|---|
| Local | Ativa na primeira instalação | 18 filmes, 19 séries e ilustrações locais. Sem confirmação regional, capas oficiais, classificações ou trailers. |
| TMDB | Selecione o país, use **Obter token no TMDB**, copie o token de leitura da API e toque em **Guardar e atualizar**. Use o token Bearer de leitura, não a chave v3 curta. | Até 20 filmes e 20 séries populares por região. Não requer instalar servidor. |
| Servidor | Configure a sua instância conforme [server/README.md](server/README.md). Indique no telemóvel a base HTTPS terminada em `/v1` e o token de dispositivo do catálogo. | Até 120 títulos por país, com a configuração máxima de três páginas. O servidor guarda as chaves dos fornecedores. |

O país inicial é o Brasil. Pode escolher Portugal, Estados Unidos ou outro código de país ISO de duas letras suportado. O servidor também exige que o país esteja na lista autorizada. A atualização automática é pedida ao Android uma vez por dia com rede. Pode atrasar por poupança de bateria ou falta de ligação. Use **Atualizar** para consultar a fonte manualmente. Confira a data exibida. Em caso de erro com a mesma configuração, o último catálogo válido é mantido. A mudança de fonte, token ou país remove o catálogo anterior. Para remover o token, selecione **Local → Desligar e remover token**.

Os dados de disponibilidade para Netflix provêm do TMDB com informação da JustWatch. A lista é uma amostra popular por país. Um título ausente pode estar disponível. A conta, perfil, plano e região da TV podem restringir a reprodução. Nem todos os títulos têm todos os metadados. O botão de trailer abre o YouTube no telemóvel. A duração de séries refere-se a um episódio de referência.

### Usar pesquisa e recomendações

- Em **Catálogo** procure por título ou género. Para descrever um ambiente ou uma história, escreva por exemplo «uma aventura para rir com meus filhos» e toque em **Pedir à IA**. Essa consulta pede uma recomendação sem iniciar a reprodução.
- Em **Definições → OpenAI → Testar ligação à API**, verifique se o modelo consegue chamar ferramentas. Guarde as alterações. A opção **Compatível** também aceita o proxy do servidor incluído, com o token de chat e o modelo configurado no servidor. Uma assinatura do ChatGPT e o saldo da API são serviços distintos. As consultas externas podem ter custos.
- «Abre a Netflix e acha um filme maneiro pra mim e baixa o volume para 15» pede uma recomendação e tenta abri-la. «Me sugere um filme de ação com menos de duas horas, sem comédia» respeita os filtros reconhecidos. «Sugere outro» e «abre esse» reutilizam o contexto.
- Em cada título pode marcar um favorito ou ocultá-lo. Escolha géneros preferidos em **Catálogo e memória**. Pode repor os títulos ocultos ou limpar todas as preferências. Um favorito só aparece na grelha quando o título está na seleção atual.
- «Qual episódio o Asuma luta e morre em Naruto?» identifica a despedida em *Naruto Shippuden*, episódio 80. «Abre o episódio em que a Wandinha dança no baile» aponta para T1E4. Acrescente «sem abrir» para pedir apenas a identificação. **Tentar outra ligação** usa um caminho alternativo para o mesmo episódio. O índice de episódios é local e parcial. A atualização diária de filmes e séries não amplia esse índice.
- **Abrir na TV** usa o identificador Netflix quando conhecido. Para os restantes títulos o app procura o nome e depende dos recursos da TV. «Reprodução por confirmar» identifica a ausência de prova sobre o vídeo. No chat, responda a **Reproduziu o que pediu?** para alimentar as estatísticas. Pode corrigir a resposta na mensagem. **Catálogo e memória → Reprodução na TV** mostra a proporção de respostas positivas e a quantidade sem resposta. As avaliações podem ser apagadas independentemente do histórico.

### Licenças e dados pessoais

O catálogo é independente da Netflix. Os metadados, capas e trailers podem ter direitos próprios. Consulte [TMDB](https://developer.themoviedb.org/docs/faq) e [condições de atribuição de disponibilidade da JustWatch](https://developer.themoviedb.org/reference/movie-watch-providers) antes de qualquer distribuição comercial. A autorização para fins comerciais não acompanha o projeto. This product uses the TMDB API but is not endorsed or certified by TMDB.

A consulta regional envia país e token à origem configurada. O app obtém capas diretamente do domínio de imagens do TMDB. Em modo de IA externa, a pesquisa pode transmitir ao fornecedor uma lista ordenada de candidatos com descrição e metadados, ou pistas sobre episódios. Favoritos, géneros e avaliações são guardados no aparelho com cifragem, sem envio de uma lista de gostos ou de métricas ao servidor. O conteúdo do chat pode revelar preferências. A cache de metadados públicos fica no diretório privado da aplicação, sem chaves. Nenhuma destas funções concede ao serviço remoto acesso de rede à televisão.

## Instalar no telemóvel

1. Abra **AI-TV-Assistant-0.4.apk** em Android 8 ou posterior. Se necessário, autorize temporariamente a instalação de apps desta origem e retire a autorização no fim. Confirme a assinatura e a soma SHA-256 se receber o ficheiro por outro canal.
2. Ligue o telemóvel à mesma rede privada que a TCL. Ative o Android TV Remote Service na TV e mantenha-o atualizado. Uma rede de convidados com isolamento de clientes pode bloquear a ligação.
3. Toque em **Ligar televisão**, selecione a TV ou introduza o IPv4 privado nas definições de rede da TV. Na primeira ligação, confirme o nome na televisão e introduza na app os seis caracteres hexadecimais do ecrã. Não escreva o código no chat.
4. Experimente **Comando** e depois escreva «Abre a Netflix» ou «Mete o volume a 20». Toque no microfone para ditar, reveja a transcrição e envie. O idioma de ditado depende do reconhecedor do Android. As sugestões preenchem o campo de texto.
5. O ícone do relógio com seta abre o histórico. Em **Definições** pode escolher um modelo externo. O modo local mantém a interpretação no telemóvel. Aceda ao comando e aos temporizadores na barra inferior.

A sessão usa o serviço Remote v2 da TV. O PIN vincula as chaves do telemóvel e da TV. Mudar ou repor este serviço pode obrigar a esquecer a TV e repetir o PIN. Se usar um IP fixo manual, volte a emparelhar após uma mudança de endereço. A aplicação não liga diretamente a endereços públicos.

## Controlo e privacidade

- Os comandos de energia são suspender e acordar. Só funcionam se o serviço continuar acessível. Não desligam a alimentação elétrica. O volume absoluto requer dados de retorno da TV.
- O chat aceita sequências em português e inglês. «Quero ver Trailer Park Boys na Netflix com o volume baixo e desliga daqui a uma hora» pede volume 15 e um alarme de 60 minutos. «Volta para onde estava» envia Voltar. Verifique os resultados no chat.
- Use as contas e subscrições já iniciadas na TV. Cada serviço decide quais ligações, títulos, perfis, botões e comandos aceita. Comprar, instalar, introduzir palavras-passe e repor o dispositivo não são operações do agente. Verifique o ecrã antes de autorizar OK.
- **Temporizador** permite um alarme ativo. O telemóvel agenda-o com AlarmManager, mesmo sem o chat aberto. Autorize alarmes exatos em Android 12 ou superior para reduzir atrasos. Sem essa autorização, a hora é aproximada. Não faça paragem forçada da app. Mantenha o Wi-Fi disponível e desbloqueie o aparelho pelo menos uma vez após reiniciar.
- Bluetooth é opcional em Android 9 ou superior. Emparelhe primeiro nas definições do sistema e escolha o dispositivo em **Televisões → Bluetooth**. Requer que o fabricante permita o perfil HID Device e a TV aceite teclados. Serve como recurso para teclas básicas quando a ligação Wi-Fi não está disponível. O perfil pode ser removido pelo Android em segundo plano.
- No modo externo, a chave, o modelo e o endereço HTTPS são definidos no telemóvel. Para a opção compatível, indique a base, por exemplo `https://servidor.exemplo/v1`. É necessário suporte a Chat Completions e a chamadas de funções. A lista inclui a interface de compatibilidade da Gemini. Adapte o identificador do modelo à sua conta. Tarifação e disponibilidade dependem do fornecedor.
- O modo externo envia o pedido, até oito mensagens recentes, o contexto de reprodução e os resultados das ferramentas ao fornecedor. Para remover a configuração externa guarde a opção **Local**. Não introduza segredos no chat. O reconhecimento de voz do sistema pode usar a rede, mesmo com preferência por ditado offline.
- Não existem capturas do ecrã da TV nem telemetria. As chaves e o histórico são guardados no armazenamento privado com cifragem AES-GCM e Android Keystore. O histórico tem um limite de 18 conversas de 100 mensagens. Reinstalar a app pode apagar estes dados.

## Complemento facultativo para a televisão

O módulo `tv` permanece na versão 0.1. Se precisar das permissões adicionais, instale **AI-TV-Companion-0.1-beta.apk** apenas em Android TV ou Google TV com Android 9 ou superior. Pode transferi-lo por USB ou pelo método de instalação de APK suportado pelo fabricante. Não é necessário para o emparelhamento Remote v2.

1. Abra AI TV Companion no lançador da TV. Leia o alcance do serviço, aceite e gere o código privado.
2. Ative **AI TV Companion** em Acessibilidade na própria TV. A ativação concede uma permissão poderosa. O sistema ou a política do fabricante podem impedi-la. Sem esta autorização use o controlo normal. Conceda também alarmes exatos na TV se pretender temporizadores locais precisos.
3. No telemóvel já emparelhado escolha **Televisões → Complemento**. Introduza os 32 caracteres do código, sem espaços, e valide. Guarde-o em privado. O PIN Remote v2 e este código têm funções diferentes.
4. O complemento procura os controlos de pesquisa e reprodução, tenta selecionar títulos exatos e pode agendar a suspensão na TV sem manter o telemóvel ligado. O temporizador indica onde foi agendado. Confirme o estado na TV se o telemóvel perder a rede. O bloqueio do ecrã não é suportado por todos os fabricantes.
5. Para revogar o acesso use **Revogar código e desativar serviço** na TV e remova o código no telemóvel. O serviço só escuta numa interface Wi-Fi ou Ethernet privada. Não encaminhe portas do router nem partilhe o segredo.

## Compilar e testar

Abra esta pasta no Android Studio com JDK 17 ou 21, SDK Android 35, Platform Tools e Build Tools 34.0.0. O wrapper Gradle 8.10.2 verifica a soma da distribuição. É necessário acesso a Google Maven e Maven Central na primeira compilação. O SDK pode ser indicado por ANDROID_HOME ou local.properties.

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :tv:assembleDebug
```

Em Windows use `gradlew.bat`. Os APK de teste ficam em `app/build/outputs/apk/debug/` e `tv/build/outputs/apk/debug/`. Os testes de interface com Robolectric geram PNG em `app/build/screens/`. Os relatórios JUnit ficam em `app/build/reports/tests/testDebugUnitTest/`.

Para assinar as suas próprias versões, crie um keystore com o alias `aitv`, defina `AITV_STORE` com o caminho absoluto e `AITV_PASSWORD` com a senha do keystore e da chave. Não coloque o ficheiro ou as senhas no repositório.

```sh
./gradlew :app:assembleRelease :tv:assembleRelease
```

Sem essas variáveis as versões release ficam sem assinatura. As versões distribuídas foram assinadas com uma chave própria da beta. Uma compilação com outra chave exige desinstalar a versão anterior e repetir a configuração. Consulte o relatório para saber o que foi testado.
