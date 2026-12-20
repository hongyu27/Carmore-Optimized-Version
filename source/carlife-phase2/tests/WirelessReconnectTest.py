"""Integration contracts against the actual reassembled development DEX."""
from pathlib import Path
import sys
import unittest

ROOT = Path(sys.argv.pop(1))
ACT = 'com/baidu/carlifevehicle/CarlifeActivity'
REC = 'CarMoreProjectionRecovery'
NS = 'com/carmore/carlife/'


def method(owner, name):
    text = (ROOT / (owner + '.smali')).read_text()
    return next(part.split('.end method')[0] for part in text.split('.method ')[1:]
                if ' ' + name + '(' in part.splitlines()[0])


def order(body, *tokens):
    for token in tokens:
        assert token in body, token
        body = body.split(token, 1)[1]


class Reconnect(unittest.TestCase):
    def test_wired_stop_redraws_only_the_selected_dock(self):
        order(method('ac1', 'J'), '->cmWiredSelected:Z', '->bind(', '->cmWiredWaiting()',
              '->cmRestoreAllowed()')
        order(method(REC, 'disconnected'), '->K(Llg;)', '->cmWiredWaiting()', '->cmWirelessWaiting()')
        waiting = method('ac1', 'cmWiredWaiting')
        order(waiting, '->cmWiredSelected:Z', 'if-eqz', '->o1:', 'if-eqz', '->H1:', 'if-eqz',
              'UsbCycle;->userStopped()', 'if-eqz', '->cmShowsWiredStop:Z', 'if-nez',
              '->R()', '->z1:', '0x3ea', '->removeMessages(', '0x3eb', '->removeMessages(',
              '->P()', '->H1:', '->setText(', 'return ', '->cmShowsWiredStop:Z', '0x7f1204cb')
        order(method('ac1', 'q'), '->cmWiredSelected:Z', '->cmShowsWiredStop:Z', 'Llg;->q()')
        for action in ('->J(', '->K(', '->O(', '->k(', '->cmChoose(', '->cmRetry',
                       '->signalChange(', '->request(', '->postDelayed(', '->cmListenWireless('):
            self.assertNotIn(action, waiting)
        order(method('ac1', 'P'), '->t1:', '->setVisibility(', '->B1:', '->setVisibility(',
              'UsbCycle;->userStopped()', '->w1:', '->setVisibility(')
        order(method('ac1','onClick'), '0x7f0a00ec', '->cmRetryWired()', 'return-void',
              '->cmChoose()', '->J(IZ)')

    def test_stale_timer_and_page_messages_cannot_restart_a_wired_stop(self):
        order(method('bd', 'handleMessage'), '->cmWiredWaiting()', '->cmWirelessWaiting()',
              '->M()', '->P()', '->Q()')
        for name in ('v', 'N', 'S'):
            order(method('ac1', name), '->cmWiredWaiting()', 'if-eqz', 'return-void')
        order(method('zb1', 'run'), 'Carlife Connect Timeout 1', '->y1:Lzb1;',
              'if-ne', 'UsbCycle;->userStopped()', 'if-nez', '0x3f3', 'Lv00;->i()')

    def test_home_and_exit_stay_distinct(self):
        order(method(ACT,'p'), '->cmExitProjection(', 'if-eqz', '->cmStopWireless()',
              'return-void', '->cmLeave()', '->cancel()', '->cmHome(')
        order(method(ACT,'z'),'Lnb2;', '0x5', '->cmStopWireless()', '->cmLeave()')
        order(method(REC,'cmStopWireless'), '0x5','->pause(', 'UsbCycle;->stop(',
              '->cancel()', '->cmResetPhoneExit()', '->cmLeave()', '->cmListenWireless()')
        for owner, name in [(ACT,'x'),(ACT,'onPause'),('r00','c'),(REC,'disconnected')]:
            self.assertNotIn('cmStopWireless',method(owner,name))
        self.assertIn('android.intent.category.HOME', method(ACT,'x'))
        self.assertNotIn('->cmHome(',method(REC,'cmStopWireless'))

    def test_persistence_before_restore_and_passive_listen_after_cleanup(self):
        order(method('com/unifiedconnect/app/AndroidRuntimeService','b'),
              'WirelessExit;->restore(', '->start(', 'CarMoreAndroidHotspot;->request()')
        order(method(ACT,'onCreate'), 'WirelessExit;->restore(', '->onCreate(')
        order(method(REC,'disconnected'), 'WirelessExit;->failed()', '->stopped:Z',
              '->K(Llg;)', '->cmWirelessWaiting()')
        order(method(REC+'$Cleanup','complete'), '->access$602(', '->k(I)V',
              'WirelessExit;->held()', '->cmListenWireless()', 'return-void', '->access$700(')
        passive = method(REC,'cmListenWireless')
        order(passive, '->held()', '->cleaning:', 'Lac1;->K()', '->carMoreHasListener()', '->carMoreArmListener()')
        for call in ('->cmChoose()', '->k(I)', '->requestRecovery()', '->request()', '->startActivity('):
            self.assertNotIn(call, passive)
        order(method('wk2','carMoreArmListener'), 'if-eqz p1', '->cmBlocked(', 'return-void',
              '->bind(', 'if-eqz p1', 'CarMoreAndroidHotspot;->request()')

    def test_offers_cannot_start_projection(self):
        start = method('v00','beginWifiProjection')
        order(start, 'Lvk2;->c:Z', 'Lwk2;->e:', 'if-ne', '->held()', '->isCleaning()',
              '->offer(', 'WirelessPrompt;->request()', 'goto', '->canAcceptLink()',
              '->allowWifiRetry(', '->claim(', '->q:', 'Lr00;->f(Z)', 'Lv00;->e()')
        order(method('r00','projectionReady'), '->activeSocketAttempt:', '0x6', '->cmBlocked(',
              'WirelessExit;->mayFinish()', 'if-nez', 'Lr00;->c()', 'Lr00;->e(Z)')
        self.assertNotIn('WirelessExit;->connected(', method('r00','projectionReady'))
        order(method('x00','run'), '0x10008', '->cmPhoneAttempt:', '->cmVideoAttempt:', '0x10059')
        order(method('mv','handleMessage'), '->cmVideoAttempt:', '->parseFrom(', '->getWidth()',
              '->getHeight()', '->F(II)Z', 'move-result v6', '->cmPhoneReady(')
        order(method(REC,'cmPhoneReady'), 'if-eqz p0', 'if-eqz p1', '0x5', 'monitor-enter',
              'Lr00;->i:Z', '->activeSocketAttempt:', 'if-ne', '->cmPhoneExitPending()',
              'WirelessExit;->connected(', 'monitor-exit')
        for name in ('valid','canAcceptLink'):
            self.assertIn('->cmBlocked(', method(REC, name))
        order(method(REC, 'cmBlocked'),'0x5', '->held()', '->cmPhoneExitPending()')
        self.assertIn('->network(', method(REC, 'hotspotState'))

    def test_failed_approval_cannot_leak_into_another_session(self):
        order(method('t00','run'), '->await()', '->activeSocketAttempt:', 'if-ne',
              '->activeSocketAttempt:', 'if-ne', '->cmFailedWireless(', 'if-nez', 'Lv00;->h()')
        order(method(REC,'cmFailedWireless'), '->managed()', 'monitor-enter',
              '->activeSocketAttempt:', 'if-ne', '->failChannels(', '->event(', 'Lr00;->c()', 'monitor-exit')
        order(method('v00','e'), '->getByName(', '->cmFailedWireless(', 'return-void', 'resolve server addr fail')

    def test_manual_feedback_is_low_frequency_and_scoped_to_one_attempt(self):
        order(method('v00','e'), '->cmPublishAttempt(', '->getByName(', '->cmPublishAttempt(',
              'Lv00;->p:I', '0x5', 'if-ne', '->beginChannels(', 'Ls00;-><init>(')
        worker = method('s00','run')
        order(worker,'Ls00;->C0:', 'Ls00;->X:', '->connect(', '->channelException(', '->countDown()')
        self.assertNotIn('LCarMoreDiagnostics;->event(', worker)
        self.assertNotIn('->getMessage(',method(NS+'WirelessExit','channelException'))
        order(method('v00','beginWifiProjection'), '->offer(', 'if-eqz', 'wireless request pending',
              '->event(', 'WirelessPrompt;->request()')
        tap=method(REC,'cmRetryWireless')
        order(tap, '->press(J)', 'if-eqz', '->tapEvent(I)', '->event(', '->tapHint(I)', '->show()')
        self.assertNotIn('wireless retry by user', tap)
        for action in ('hotspot', 'retry', 'confirm', 'wait'):
            self.assertIn('action=' + action, method(NS+'WirelessPrompt','tapEvent'))
        self.assertIn('action=manual',method('r60','run'))
        self.assertIn('->retryRemainingMs()',method(NS+'WirelessPrompt','update'))

    def test_clicks_and_restores(self):
        click=method('ac1','onClick')
        self.assertEqual(2, click.count('->cmRetryWireless()'))
        for name in ('J','N','cmWirelessWaiting'):
            self.assertNotIn('->cmRetryWireless()', method('ac1',name))
        order(method(REC,'cmRetryWireless'), 'WirelessPrompt;->click()',
              'WirelessExit;->press(J)', 'if-eqz', '->cmResetPhoneExit()')
        order(method('v00','k'),'->cmBlocked(', '->deferModeSwitch(', 'Lwk2;->h()', '->cmDispatchWireless(')
        order(method('vk2','dial'),'Lv00;->a()', '->beginWifiProjection(')
        selection = '->cmChooseTransport(I)' if '->cmChooseTransport(I)' in click else '->cmChoose()'
        order(method('r60','run'), '->managed()', 'Lr00;->h:Z', 'Lr00;->i:Z', '->typed(', selection, '->deferModeSwitch(', '->e()')
        order(method('v00','e'), '->cmBlocked(', 'Lr00;->h:Z', 'Lr00;->i:Z', 'Lr00;->c()', 'return-void', '->cmPublishAttempt(')

    def test_one_flag_no_device_details_and_no_new_network_workers(self):
        for owner in ('WirelessExit','WirelessPrompt'):
            text=(ROOT/(NS+owner+'.smali')).read_text()
            for token in ('->putString(', '->startActivity(', '->sleep(', '->join(',
                          'Ljava/net/Socket;', 'Ljava/lang/Thread;', '->setWifiEnabled('):
                self.assertNotIn(token, text)
        self.assertIn('->putLong(',method(NS+'WirelessExit','save'))
        order(method(REC,'cmDispatchWireless'), '->recovery:', '->dispatch(')


if __name__ == '__main__':
    unittest.main()
