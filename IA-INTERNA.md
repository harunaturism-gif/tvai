# TVAI 0.6.1 • IA no telemóvel

A versão anterior dependia do suporte a Gemini Nano para gerar texto no telemóvel. A 0.6.1 acrescenta um classificador integrado e uma opção de geração local em aparelhos de 64 bits, incluindo aparelhos sem AICore. Mantém o mesmo pacote Android e as preferências. O APK e o AAB continuam em modo de teste comercial.

## Utilização

1. Instale o APK sobre a versão 0.6. No menu lateral, abra **IA local**, ou escreva «IA interna».
2. Toque em **Experimentar recomendações offline**. O classificador pode responder a «Tô precisando dar umas boas risadas hoje» e «Isso é sobre o quê?». O cartão apresenta dados do catálogo. O motor pode recusar uma classificação ambígua. As recomendações dependem do catálogo local e dos filtros de títulos ocultos e vistos.
3. Para conversar livremente sem serviço externo, transfira o **Qwen3 0.6B INT4** a partir desse painel. Utilize uma ligação Wi-Fi e mantenha o app aberto até terminar. São 347 251 840 bytes de transferência. Reserve 900 MB para os pesos, a cache e margem de trabalho. O Android pode interromper a instalação se encerrar o processo. Uma nova tentativa recomeça a transferência. A transferência utiliza HTTPS e pode usar dados móveis se mudar de rede.
4. Com a opção de conversa ativa, pergunte «Como se cria suspense no cinema?» no campo do Qwen. No chat, escreva `/qwen` seguido de um espaço e da pergunta para forçar uma resposta apenas de texto. O painel permite remover os pesos e a cache. Não é preciso instalar nada na TV.
5. O ditado do Android pode usar rede. Para testar o processamento sem internet use o teclado, selecione **Local** nas definições, não solicite pesquisas externas e mantenha o Wi-Fi local para comunicar com a TV.

## Como funciona

| Camada | Execução | Limite de autoridade |
|---|---|---|
| Comandos nativos | Regras determinísticas, ligações v2 e ferramentas da 0.6 | A autorização e a verificação de estado continuam no executor |
| TVAI · IA interna | Classificador linear SVM multiclasse, com TF-IDF de sequências de 3 a 5 caracteres, sem instalação adicional | Pode filtrar por género, procurar outra sugestão e descrever o título anterior. Não produz comandos |
| Qwen3 0.6B INT4 | LiteRT-LM 0.13.1 em CPU, dois fios de execução, limite de contexto de 1 280 tokens e resposta progressiva | Conversa e seleção por índice dentro de uma lista curta. Não recebe a lista de ferramentas. Apenas o plano validado pode pedir reprodução |
| Gemini Nano | AICore com ML Kit quando o aparelho disponibiliza o modelo e a opção está ativa | Mantém a integração existente para conversa e ordenação |
| API externa | Apenas se o utilizador configurar um fornecedor e a conversa local Qwen não estiver selecionada | A geração local não envia respostas ao fornecedor. Testar a chave é uma operação explícita separada |

O comando direto `/qwen` termina em resposta textual ou indicação de indisponibilidade, mesmo se contiver uma ordem para a TV. A geração recebe um excerto curto de até quatro linhas de conversa, o último título quando reconhecido e a pergunta. O sistema limita o pedido e não utiliza uma chave de API para o modelo local. A interface indica a origem da resposta. O catálogo TMDB, o ditado e os serviços Google podem utilizar a internet de forma independente.

O classificador tem 11 classes, incluindo uma de rejeição. A confiança é estimada pela margem das decisões e pela diferença entre os dois melhores resultados. Não é uma probabilidade calibrada. O modelo foi treinado com exemplos originais em seis línguas e prefixos combinados, sem dados do utilizador. O ficheiro tem 286 700 bytes, 5 246 atributos e 3 809 amostras de treino geradas por combinação. Estes números não medem precisão. O APK contém o ficheiro `offline.bin` e a inferência em Kotlin. Para o reproduzir, utilize Python com scikit-learn 1.8.0 e NumPy e execute `OPENBLAS_NUM_THREADS=1 python3 scripts/train_offline.py`.

## Modelo opcional e distribuição

- [Pesos e ficha técnica](https://huggingface.co/litert-community/Qwen3-0.6B-int4) da variante `qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm`, revisão `01d8620f3233a158edc2aa2c84f5d5e3fa0c02c0`. A ficha indica Apache-2.0 e identifica inglês e chinês. Português e os restantes idiomas exigem avaliação adicional.
- O cliente escreve num ficheiro temporário privado, verifica comprimento e SHA-256, e só então torna o modelo utilizável. A nova sessão confere a integridade ao primeiro uso. O ficheiro não entra na cópia de segurança. Uma falha de integridade impede a inferência. No painel remova o ficheiro e transfira novamente se necessário.
- O filtro de compatibilidade da app exige processo de 64 bits, pelo menos 2 800 MiB de memória total reportada e dispositivo sem classificação de pouca memória. A inferência verifica ainda a memória disponível. São limites de engenharia, sem certificação do fabricante. O runtime inclui bibliotecas arm64-v8a e x86_64.
- [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM) declara Apache-2.0 no POM. As licenças e avisos do AAR acompanham o APK em [LiteRT-LM-0.13.1-notices.zip](app/src/main/resources/LiteRT-LM-0.13.1-notices.zip). A geração usa CPU local e pode demorar, aquecer o aparelho ou falhar sob pressão de memória. O encerramento do motor após cada pedido reduz a residência de memória, com custo de reinicialização. O arranque nativo pode demorar a responder ao cancelamento.

## Evidências e limites

Passaram os [125 testes Android/JVM](verificacao-0.6.1/testes/android.xml). Entre eles estão a classificação de novas frases em seis línguas, as perguntas sobre a recomendação anterior, a rejeição de pedidos fora do âmbito do classificador, a integridade e o cancelamento de transferências simuladas, a recomendação sem Nano e o isolamento de `/qwen` quando falta o modelo.

[Compilação](verificacao-0.6.1/testes/gradle.txt) · [Assinatura do APK](verificacao-0.6.1/testes/apk.txt) · [Validação do AAB](verificacao-0.6.1/testes/aab.txt) · [Capturas da interface](verificacao-0.6.1/layout/)

O teste em Robolectric API 34 mostrou a recomendação no chat em memória. Nesse ambiente simulado o AndroidKeyStore não permitiu guardar o histórico cifrado e o aparelho simulado não reunia os requisitos do Qwen. A assinatura do APK coincide com a da 0.6. A instalação sobre dados de um telemóvel real e a preservação do histórico ainda exigem confirmação física.

O [teste de inferência](scripts/SmokeQwen.java) executou o modelo real em Linux x86_64 com a versão JVM do LiteRT-LM 0.13.1. O ficheiro dos pesos coincidiu com o SHA-256 publicado. A pergunta em português sobre a diferença entre série e filme produziu [texto em português](verificacao-0.6.1/testes/qwen.txt). O modelo generalizou indevidamente ao sugerir que os filmes têm histórias mais complexas. Este ensaio confirma geração de texto, sem validar qualidade factual ou velocidade em Android.

Faltam testes da transferência HTTP pelo próprio telemóvel, da execução dos binários Android em ARM64, da partilha de RAM com outras apps, do consumo de bateria e da ligação a uma televisão real. Não foi usada uma API comercial para gerar a resposta de teste. A integração de faturação continua desativada neste pacote.
