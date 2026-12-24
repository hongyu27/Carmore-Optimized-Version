"""Run on the re-disassembled development DEX, after the U006 checks."""
from pathlib import Path
import sys
import unittest

ROOT = Path(sys.argv.pop(1))
U011 = '--u011' in sys.argv
if U011:
    sys.argv.remove('--u011')
ACT = 'com/baidu/carlifevehicle/CarlifeActivity'
NS = 'com/carmore/carlife/'


def method(owner, name):
    text = (ROOT / (owner + '.smali')).read_text()
    return next(part.split('.end method')[0] for part in text.split('.method ')[1:]
                if ' ' + name + '(' in part.splitlines()[0])


def order(body, *tokens):
    for token in tokens:
        assert token in body, token
        body = body.split(token, 1)[1]


class ProjectionTest(unittest.TestCase):
    def test_the_wire_has_two_coordinate_pairs_and_no_touch_trace_strings(self):
        order(method('qb2','cmRoute'), '->cmReset(', 'move v11, p2', 'TouchGuard;->filter(',
              'IIIIIIIIZ)Landroid/view/MotionEvent;', 'PictureGesture;->accept(')
        action = method('qb2','f')
        self.assertNotIn('->toHexString(',action)
        self.assertNotIn(' x = ',action)
        self.assertNotIn('MotionEvent;->toString()',method(ACT,'onTouchEvent'))
        order(action,'->cmMove(', '->setX(', '->setY(', '->setPointerx(', '->setPointery(', '->setAction(')

    def test_usb_wait_is_measured_before_the_existing_lock_and_after_owner_check(self):
        body = method('o','cmWrite')
        order(body,'TouchTiming;->usb(', '->elapsedRealtime()', 'monitor-enter p0',
              '->cmCurrent()', '->cmUsb:', 'if-ne ', 'TouchTiming;->acquired(J)V',
              '->f(I[B[B)I', 'TouchTiming;->complete(I)V', 'monitor-exit p0')
        self.assertEqual(1,body.count('->f(I[B[B)I'))
        self.assertNotIn('->sleep(',body)
        self.assertNotIn('->event(',body)

    def test_low_memory_wide_default_is_before_migration_and_never_saved(self):
        body = method('xh2', 'l')
        order(body, '"user_video_resolution"', 'Liq1;->s(', 'if-ltz v0,', 'goto',
              'LCarMoreLowMemory;->matches(', 'if-eqz v0,', '->P1:', 'if-eqz v0,',
              '->a1:', 'PictureLayout;->lowMemoryDefault(', 'return v0',
              'const/4 v0, 0x3', 'return v0', 'const/4 v0, 0x0', 'return v0',
              'Lxh2;->b:Z', 'Liq1;->E(')
        self.assertEqual(1,body.count('Liq1;->E('))
        order(method('xh2','i'), 'Lxh2;->l()I', '0xd')
        order(method('l42','p0'), 'Lxh2;->i()I', 'Lxh2;->c:')

    def test_one_encoder_pair_with_manual_override_and_original_fallback(self):
        choose = method(ACT,'m')
        order(choose,'Lxh2;->k()Z','Lxh2;->i()I','Lxh2;->o(I)[I','->a1:',
              'Lj31;->S()I','Li31;->I0:', 'PictureLayout;->choose(', '->cmOriginalSize()')
        self.assertNotIn('->e1:',choose)
        request = method(ACT,'K')
        self.assertEqual(1,request.count('->m()[I'))
        order(request, 'deferBackgroundSurfaceVideo','->m()[I', '->H1:', '->I1:',
              '0x18','Li31;->h0(II)[I','PictureLayout;->request(II)V',
              '->setWidth(I)','->setHeight(I)','->setFrameRate(I)')
        order(method(ACT,'q'), '->lastRequest()', '->J1:', '->F(II)Z', '->m()[I', '0x500', '0x2d0')

    def test_reply_keeps_phone_confirmation_and_both_encoder_sizes(self):
        order(method('mv','handleMessage'), '->getWidth()', '->getHeight()', '->F(II)Z',
              '->cmPhoneReady(', 'PictureLayout;->reply(IIZ)V', '->q()[I','->J1:', '->K1:',
              'Lqb2;->G0:', 'Lqb2;->H0:', 'encoder-init', '->k(Ljava/lang/String;)V')

    def test_one_layout_listener_and_no_network_or_decoder_calls_when_resizing(self):
        order(method(ACT,'k'), '->a1:', '->e1:', '->J1:', '->K1:', 'PictureLayout;->fit(', '->n()[I')
        order(method(ACT,'cmBounds'), '->cmResizeTouch()', '->E0:', '->F0:', '->j(IIII)V')
        order(method(ACT,'onDestroy'),'PictureLayout;->detach()', 'Lqb2;->cmDetach(')
        order(method(ACT,'surfaceChanged'), '->cmSameSurface(', 'return-void', '->H(')
        order(method(ACT,'cmSameSurface'), '->consumeResize(', '->i1:', '->j1:', '->isValid()Z',
              '->g1:', 'Lb70;->c:', 'Lb70;->b:')
        self.assertIn('->H(',method(ACT,'surfaceCreated'))
        self.assertIn('surface-rebind',method(ACT,'H'))
        for source in (method(ACT,'cmBounds'),method(ACT,'cmSameSurface'),
                       (ROOT/(NS+'PictureLayout.smali')).read_text()):
            for forbidden in ('->K(Ljava/lang/String;)', '->i(Landroid/view/Surface;', '->startActivity(',
                              '->recreate()', '->postDelayed(', 'Hotspot;', 'AudioTrack;'):
                self.assertNotIn(forbidden,source)
        self.assertIn('LCarMoreDiagnostics;->event(',method(ACT,'cmPictureEvent'))

    def test_decoder_format_changes_are_scoped_and_do_not_touch_the_phone_canvas(self):
        order(method("b70","j"), "->configure(", "->start()V", "FirstFrame;->start(", "->cmBindOutput(")
        order(method("b70","B"), "FirstFrame;->stop(", "VideoHealth;->stop(", "->A()V",
              "if-ne v0, v1,", "iput-object v1, p0, Lb70;->b:", "->cmOutput:")
        order(method("b70","e"), "FirstFrame;->stop(", "->cmOutput:", "VideoHealth;->stop(")
        for drain in ("o","l"):
            body = method("b70",drain)
            self.assertEqual(1, body.count("DecodedOutput;->changed("))
            if U011 and drain=="o":
                # Stale result is returned without rendering or first-frame accounting.
                self.assertEqual(2,body.count("->releaseOutputBuffer("))
                order(body,"Lk;->cmCurrent()Z","->releaseOutputBuffer(","return-void",
                      "FirstFrame;->before(","->releaseOutputBuffer(","FirstFrame;->after(")
            else:
                self.assertEqual(1,body.count("->releaseOutputBuffer("))
            self.assertIn("-0x2",body)
        order(method(ACT,"cmCurrent"), "->P1:", "->j1:", "->isFinishing(", "->isDestroyed(",
              "->e1:", "->g1:", "->isValid(", "Lr00;->i:", "Lb70;->J:", "Lb70;->c:", "Lb70;->b:")
        order(method(ACT,"onPause"), "FirstFrame;->pause()", "PictureLayout;->surfaceLost()")
        observer = (ROOT/(NS+"DecodedOutput.smali")).read_text()
        self.assertIn("->getOutputFormat()",observer)
        for forbidden in ("Lqb2;", "->releaseOutputBuffer(", "->configure(", "->startActivity("):
            self.assertNotIn(forbidden,observer)

    def test_black_bar_filter_and_socket_ownership_survive_resize(self):
        order(method('mb2','onTouch'),'->local(', '->cmRoute(', '->recycle()')
        order(method('qb2','cmRoute'), '->cmReset(', 'TouchGuard;->filter(', 'PictureGesture;->accept(',
              '->f(Landroid/view/MotionEvent;)', 'GestureDetector;->onTouchEvent(')
        self.assertIn('PictureGesture;->clear()',method('qb2','cmReset'))
        order(method('qb2','cmResizeTouch'), 'PictureGesture;->cancel()', '->cmSocket:',
              'Lv00;->k:', '->modern()', '->f(Landroid/view/MotionEvent;)', 'TouchGuard;->reset(', '->recycle()')


if __name__ == '__main__':
    unittest.main()
