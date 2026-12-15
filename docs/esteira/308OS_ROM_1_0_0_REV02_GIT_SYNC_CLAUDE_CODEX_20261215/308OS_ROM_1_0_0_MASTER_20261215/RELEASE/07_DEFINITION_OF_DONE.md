# Definition of Done 1.0.0

**Codigo**: todos os PRs mergeados, sem modificacao local, branch/sha e tests reproduciveis. **ROM**: system image e 3 pacotes assinados, patch GOC comprovado dentro da imagem, assinatura/particao/hardware/coisas permitidas checados. **App**: versionName1.0.0, versionCode monotonic, sem debug em producao, preserva dados e funcionamento existente. **Experiencia**: Wheel Control operacional e aprendizado, Audio 308 com Undo e boot, Conexoes, Blackbox, Trips e estatisticas, Cockpit/AA. **Campo**: HFP, re, FM, OBD, AA e volante pass com evidencias. **Seguranca**: sem logs pessoais ou flash automatico sem operador.

Itens experimentais que ainda nao tenham protocolo confirmado ficam presentes como menus de pesquisa desativados, sem autopromessa: Trip A reset CAN, relogio da tela superior e tensao CAN. Entram como features ativas em patch release apos dados fisicos, nunca com comandos inventados. Se Bluetooth nativo nao aguentar os ensaios, corrigir RC e repetir; nao chamar 'final' por calendario.

Entrega final para o usuario: `ROM_100_NATIVE` USB, build logs, APK standalone correspondente, documento COMO INSTALAR, COMO RETORNAR, video/prints e resumo de como ficou cada subsistema. Relatorio de dependencia NWD: o que foi eliminado na UI e o que permanece como backend.
