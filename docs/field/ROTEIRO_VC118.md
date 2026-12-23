# Roteiro da vc118 TESTE (visita de 23/12/2026, 17:40)

O kit (peças ESP32) não está no carro. Nesta visita valem K01 a K05; do kit, só a tela vazia e o interruptor.

## Preparar (Claude, carro parado, depois do "ok" do Bruno)
1. Conectar e conferir: vc117 instalada, um só processo `br.os308.shell`.
2. Backup dos dados em `backups/app_20261223_pre_vc118/`, conferindo tamanho e SHA-256.
3. `adb install -r` da vc118 TESTE; conferir um processo só e nenhum `FATAL` no logcat.
4. Abrir o logcat em `diagnostics/drive_20261223_1740/`.

Volta: `adb install -r -d backups/apk/117_launcher_TESTE_aa4098a31969.apk`. O `-d` só funciona em APK depurável.

## Parado
- [ ] Início: "Portas e mala: ok" com tudo fechado; abrir uma porta e ver se o texto cabe (K01).
- [ ] Ajustes › Viagens: o botão que estava sem texto e os três da linha dele (K01).
- [ ] Ajustes: "Medir desempenho e saúde do motor" e "Kit do carro" ligados; o teclado não abre sozinho.
- [ ] Carro › Mais › Diagnóstico: abrir "Saúde do motor", "Desempenho" e "Kit do carro". O kit deve dizer que não há módulo.
- [ ] Desligar e ligar o "Kit do carro": o app segue normal.
- [ ] Motor ligado: o OBD não acusa falha por dado que o carro não tem (K02).

- [ ] Início: abrir outra tela e voltar; a folha balança em cerca de 1 s. Se não, ler `settings get global animator_duration_scale` (0 desliga toda animação).

## Andando, em uso normal
- Folha ECO: depois de 2 km ganha cor (verde, amarelo ou vermelho) e não volta a cinza por uma falha curta do OBD.
- Não olhar nem tocar na tela: os dados ficam gravados.
- "Desempenho" mostra só "disponível com o carro parado".
- O logcat registra borboleta, rotação e velocidade. A pergunta é se a borboleta deste carro passa de 70%: sem isso, nenhuma arrancada é guardada.
- Não fazer arrancada nem frenagem forte para o teste.

## Parado de novo
- [ ] Desempenho: quantas marchas aprendeu ("aprendendo: N de 5") e se a marcha estimada faz sentido.
- [ ] Desligar a ignição, esperar 10 s e religar: "Saúde do motor" mostra uma viagem a mais, uma só ("juntando dados: 1 viagem").

## Resultado
Visto na central em 23/12, das 17:42 às 18:05, com o Bruno dirigindo. Telas abertas só com o carro parado (velocidade 0 pelo OBD). `FEITO_CAMPO` só com a resposta do Bruno.

| Item | Resultado |
|---|---|
| Instalação | 117 para 118 às 17:42:57, dados mantidos. A tela ficou preta cerca de 35 s até mandar o intent HOME: mandar sempre logo após instalar. |
| Folha ECO, cor | Vista a 40 km/h: "35,7% pior", vermelha, com "parcial". Antes de 2 km fica cinza, como previsto. |
| Folha ECO, movimento | Anima. A central estava com `animator_duration_scale=0.0`, que desliga toda animação do Android; mudado para 1.0. Origem do 0.0 desconhecida; conferir se volta depois de reiniciar. |
| K02, OBD sem falha falsa | Falhava no primeiro minuto de cada conexão: o primeiro `0100` volta com um "OK" no meio e o mapa não era lido. Depois do mapa lido (17:45:10), nenhum `partial`. Corrigido na vc119. |
| Borboleta | Máximo de 85,1% e, depois, 82,7%: passa de 70%, então o limiar da arrancada serve neste carro. |
| Desempenho | Abre parado; "sem medida ainda" e "aprendendo: 1 de 5" marchas às 17:53. |
| Saúde do motor | Abre; "0 viagens", esperado antes de desligar a ignição. |
| Kit, Freios, Ar | Abrem e dizem que não há módulo ou dado. |
| Pneus | Abre. A edição ficava disponível andando; na vc119 ela some no modo condução. |
| Portas e mala (K01) | Não deu para ver o "ok": a caixa CAN não enviou o estado das aberturas ("Portas: sem dados"). |
| Correção longa | 43,0% a 43,8% o tempo todo, parecido com os dias 21 a 23. A tela Mais já avisa "mistura muito corrigida, verificar". |
| vc119 | Instalada às 18:09 com o carro parado. Na reconexão, o mesmo "OK" veio na resposta e o status foi direto a `ok`: K02 visto no carro. |
| Calibração do consumo | Às 17:58:28 alguém tocou "Desfazer" na tela Calibração: o fator foi de 1,098 a 1,000 (versão 2). Desde então os litros são estimados cerca de 9% menores e a folha fica cinza, com "estimado", que é a regra para consumo sem calibração. Não foi refeita: depende do Bruno. |
| Fluidez | Antes, em `interpret-only`: 12 trocas de aba parado, 63% de quadros lentos, mediana de 18 ms. A vc119 foi compilada em `speed` às 18:11 (conferido no `dumpsys`), mas a visita acabou sem uma parada longa o bastante para medir o ganho. |
| Fim da visita | Central saiu da rede por volta das 18:15, com o motor desligado. Às 18:15:06 houve um `partial` com o carro sem responder ao `0100` (`UNABLE TO CONNECT`): sem o mapa, o `NO DATA` conta como antes. |
| Não visto | Ajustes › Viagens e Avançado; uma viagem em Saúde do motor depois de religar; marchas aprendidas no fim. |
| Estabilidade | Nenhum crash ou ANR do app. |

O intent HOME não troca de aba quando o app já está na frente; para voltar ao Início, tocar na aba.
