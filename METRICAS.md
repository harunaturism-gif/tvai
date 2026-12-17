# Medir utilização, publicidade e compras

Nesta beta os identificadores publicitários são de teste e as compras estão bloqueadas. Os resultados de testes e a avaliação «Reproduziu o que pediu?» não constituem dados financeiros. Não foi instalado um SDK adicional de análise de comportamento.

## Preparar a leitura

Selecione `pt.aitv.assistant`, o período, a moeda, o fuso horário e mercados equivalentes. Exclua faixas internas, dispositivos de teste e períodos de lançamento parcial sempre que os painéis o permitam. Exporte CSV com a data da consulta e preserve as definições. Use a mesma unidade em ambos os lados de um rácio. Separe pagamentos brutos, estimativas e valores liquidados.

| Pergunta | Fonte | Leitura |
|---|---|---|
| Quantas pessoas usam a aplicação? | Play Console → Estatísticas → Utilizadores ativos | Selecione utilizadores ativos diários (DAU) ou mensais (MAU) e verifique a janela do painel, normalmente 28 dias para MAU. Não some os DAU para obter pessoas únicas no mês. |
| Quantas voltam? | Play Console → Estatísticas → Retenção, conforme disponibilidade | Compare coortes de primeira abertura no mesmo mercado. Retenção no dia 7 é o número da coorte que regressou nesse dia dividido pelo tamanho da coorte. Conservar a instalação e voltar a abrir a app são medidas distintas. Só publique D1, D7 e D30 se o painel disponibilizar a medida apropriada. |
| Quantos anúncios foram apresentados? | AdMob → Relatórios → Atividade dos anúncios | Filtre por aplicação, unidade de banner e país. Compare pedidos, pedidos correspondidos, impressões e ganhos estimados. |
| Qual é o preenchimento? | AdMob → Atividade dos anúncios | Taxa de correspondência = pedidos correspondidos / pedidos. Taxa de apresentação = impressões / pedidos correspondidos. Impressões / pedidos mede o resultado combinado. O utilizador pode fechar o histórico antes de ver o banner. |
| Quanto rende a publicidade? | AdMob → Relatórios e Pagamentos | eCPM = 1 000 × ganhos estimados / impressões. Compare ganhos finais após ajustes de tráfego inválido. Premium não gera pedidos de anúncios. |
| Quantas compras foram concluídas? | Play Console → Gestão de encomendas, relatórios financeiros e produtos únicos | Filtre `tvai_premium`. Exclua testes, pendentes e canceladas. Concilie reembolsos, estornos, taxas, impostos e câmbios com os relatórios de pagamentos. |
| Qual é a conversão? | Play Console → Compradores e estatísticas | Novos compradores únicos / utilizadores Free elegíveis expostos à oferta, no mesmo intervalo. Sem contagem de exposição, reporte apenas o rácio aproximado de novos compradores sobre utilizadores ativos, com o denominador identificado. A conversão da ficha da loja mede instalações. |
| Qual é o ARPU? | Exportações conciliadas de Play e AdMob | Some receita publicitária e receita líquida de compras do período e divida pelos utilizadores ativos únicos da mesma janela, incluindo Premium. Para ARPDAU diário, use a receita do dia e DAU desse dia. Não divida por zero nem misture valores líquidos e brutos. |

Alguns relatórios têm limiares mínimos, janelas fixas, atrasos e diferenças de consentimento ou atribuição. Se faltar uma medida, indique «indisponível». Sem identificar pessoas entre serviços não há como reconstruir com precisão cada funil. Estes painéis dispensam um servidor próprio para começar.

## Privacidade e controlos

Os painéis não precisam de PIN, endereços da TV, mensagens, histórico de conteúdos, áudio ou chaves. Não inclua esses dados em pedidos publicitários. Restrinja acesso às exportações financeiras. Para comparar versões, mantenha mercado e canal constantes, registe mudanças de consentimento e preserve a opção sem anúncios.

Fontes oficiais para consulta

- [Estatísticas da aplicação no Play Console](https://support.google.com/googleplay/android-developer/answer/139628)
- [Relatórios financeiros do Google Play](https://support.google.com/googleplay/android-developer/answer/6135870)
- [Relatórios AdMob](https://support.google.com/admob/topic/7383090) e [taxa de apresentação](https://support.google.com/admob/answer/3436475)
- [Integração de faturação](https://developer.android.com/google/play/billing/integrate) e [testes de compra](https://developer.android.com/google/play/billing/test)
