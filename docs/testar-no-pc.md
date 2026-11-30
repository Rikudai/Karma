# Testar o Karma no PC

Há dois jeitos. O primeiro não precisa de emulador, hipervisor, internet nem conta.

## 1. Prévia interativa (comece por aqui)

Roda as telas de verdade com dados inventados. Dá para clicar em quase tudo: concluir, perder, atribuir,
criar tarefa, trocar de grupo. Nada é salvo: ao sair da prévia, volta ao começo.

1. Abra o **Android Studio**. Na primeira vez, o assistente pode pedir o SDK: aponte para
   `C:\Users\Rikudai\AppData\Local\Android\Sdk`.
2. **Open** e escolha a pasta `C:\Users\Rikudai\Documents\Projetos\App Android\Karma`. Se ele perguntar,
   escolha **Trust Project**.
3. Espere a barra de baixo terminar o **Gradle Sync** (a primeira vez demora alguns minutos).
4. Aperte **Shift** duas vezes, digite `Previas.kt` e abra.
5. No canto superior direito do editor, escolha **Split** (ou **Design**).
6. Se aparecer **Build & Refresh**, clique nele.
7. Passe o mouse sobre a prévia **1. App** e clique no botão de modo interativo (**Interactive Mode**).
8. Use o mouse como dedo. Para sair, clique em **Stop Interactive Mode**.

As outras prévias mostram o tema claro, a letra em 200%, o convite da IA, o pacote de ícones e os rostos de karma. Ao mudar uma cor
em `ui/Tema.kt`, a prévia muda junto.

Não funciona na prévia: servidor, notificações, escolher foto e IA. Criar grupo e lista usa um diálogo com
teclado, que pode ser limitado no modo interativo.

## 2. Emulador (app completo, com o servidor de verdade)

O emulador instalado (`Pixel_API37`) só liga com um hipervisor, e hoje este PC não tem nenhum ligado. A
virtualização já está ativa na BIOS. Falta um recurso do Windows:

1. Menu Iniciar, digite **Ativar ou desativar recursos do Windows** e abra.
2. Marque **Plataforma do Hipervisor do Windows** e clique em **OK**.
3. Reinicie o PC.
4. Confira no PowerShell. A resposta deve dizer `WHPX ... is installed and usable`:

       & "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe" -accel-check

Para desfazer, desmarque a mesma caixa e reinicie. O outro driver (AEHD) será encerrado em 31/12/2026, por isso
não vale a pena instalar. Alguns antitrapaças e programas de máquina virtual reagem ao hipervisor ligado: se um
jogo reclamar, desmarque.

Depois, no Android Studio, com o projeto aberto:

1. **View > Tool Windows > Device Manager** e clique no triângulo ao lado de `Pixel_API37`.
   A primeira partida leva alguns minutos.
2. Na barra de cima, confira se o aparelho escolhido é `Pixel_API37` e se a configuração é **app**.
3. Clique no triângulo verde **Run 'app'** (Shift+F10). O app instala e abre.
4. Entre com uma conta de `.local\contas-de-teste.txt`. O teclado do PC funciona no emulador.
5. Para testar como casal: **Device Manager > + > Create Virtual Device**, crie um segundo aparelho, ligue os
   dois e escolha **Select Multiple Devices** na lista de aparelhos antes do Run.

Útil durante o teste:
- **Logcat** (barra de baixo): filtre por `package:mine level:error` se o app fechar sozinho.
- Para ver o tema claro e escuro ou a letra grande: Configurações do próprio Android do emulador.
- Para testar a foto: arraste um JPEG para a janela do emulador e escolha no Perfil.

O que o emulador não prova: a IA (o Gemma 4 pede 6 GB de memória, e o Gemini Nano só existe em celular), a
bateria e o atraso real das notificações.

Fontes: [aceleração do emulador](https://developer.android.com/studio/run/emulator-acceleration) e
[prévias do Compose](https://developer.android.com/develop/ui/compose/tooling/previews).
