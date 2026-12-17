# Alterações na Beta 0.5

Atualização de `pt.aitv.assistant`, código 6 para 7. As versões anteriores do relatório e do backlog estão em `verificacao-0.4`.

- **Energia e alarme**. Removido o envio de SLEEP no comando Desligar. O botão, o chat e o temporizador partilham a rotina de POWER condicionada ao estado ligado. O alarme grava a tentativa antes da transmissão e tenta novamente apenas quando ainda é seguro. Há registo do último resultado.
- **Ligação**. Wi-Fi com PIN e TLS. Lista sem repetições por endereço, armazenamento por identidade e nova tentativa de ligação após mudança de IP. O endereço manual passa às opções avançadas. Saem Bluetooth, emparelhamento secundário e instalação na TV do fluxo móvel.
- **Conversa**. Seletor de televisão no topo, histórico pesquisável no menu lateral, respostas progressivas, formatação básica, temas do sistema e cartões de títulos. O botão + dá acesso ao teclado, comando, alarme, Cast, ficheiros, câmara e painel de espelhamento do Android.
- **Inteligência**. Comandos determinísticos têm prioridade. Gemini Nano é opcional em aparelhos compatíveis. Mantêm-se OpenAI, Gemini e APIs compatíveis, com funções validadas. Introdução, resumo, avanço, posição e próximo episódio têm intenções distintas.
- **Catálogo**. Pesquisa e descoberta TMDB com disponibilidade JustWatch por país, subscrições, idiomas, duração, títulos vistos, temporadas, comparação de acontecimentos e cache SQLite. O índice de termos passou a cobrir também episódios sem endereço de reprodução.
- **Qualidade**. Exportação local de diagnóstico sem argumentos de ferramentas, testes de energia, alarme, catálogo regional, comandos e interface. Consulte o [relatório](RELATORIO.md) para a cobertura real.
