import unittest
from unittest.mock import patch, MagicMock
from main import *


class Pipeline(unittest.TestCase):
    def setUp(self):
        self.now = datetime.now(UTC)
        self.row = next(demo(self.now))
        self.db = database(':memory:')
        self.addCleanup(self.db.close)
        self.p = dict(name='Test', evidence='Java, Spring Boot', subject='{role}',body='{skills}', followup='Following up')
        self.addr = 'team0@example.org'
        self.msg = compose(self.p,self.row,self.addr,'test@example.org')

    def send(self, days=0, live=False):
        old = self.db.execute('SELECT * FROM history').fetchone() if days else None
        msg = compose(self.p,self.row,self.addr,'test@example.org',old)
        if days:
            self.assertEqual(msg['References'],old['mid'])
            self.assertEqual(msg['In-Reply-To'],old['mid'])
        return dispatch(self.db,self.p,self.row,msg,self.now+timedelta(days=days),bool(days),live)

    def test_window(self):
        for hours,ok in [(0,True),(23.99,True),(24,False),(-1,False)]:
            self.row['published_at']=(self.now-timedelta(hours=hours)).isoformat()
            self.assertEqual(bool(screen(self.row,self.now)[1]),ok)

    def test_filters(self):
        for key,value in [('country','CA'),('text','No C2C'),('title','Java QA Engineer'),
                          ('text','C2C W2'),('text','C2C hotlist'),('text','C2C bench sales'),
                          ('text','C2C Canada'),('published_at','yesterday'),('text','C2C a@example.org b@example.org')]:
            self.assertFalse(screen({**self.row,key:value+' '+self.addr if key=='text' else value},self.now)[1])

    def test_evidence(self):
        self.assertEqual(self.msg.get_content().strip(),'Java, Spring Boot')

    def test_follow(self):
        self.assertTrue(self.send())
        self.assertFalse(self.send())
        self.assertFalse(self.send(6))
        self.assertTrue(self.send(7))
        self.assertFalse(self.send(8))

    @patch('main.imaplib.IMAP4_SSL')
    def test_reply(self,imap):
        self.send()
        mid=self.db.execute('SELECT mid FROM history').fetchone()[0]
        box=imap.return_value.__enter__.return_value
        box.search.return_value=('OK',[b'1'])
        box.fetch.return_value=('OK',[(b'',f'From: {self.addr}\r\nReferences: {mid}\r\n\r\n'.encode())])
        sync(self.db,'test','dummy')
        self.assertFalse(self.send(8))

    @patch.dict(os.environ,GMAIL_EMAIL='test',GMAIL_APP_PASSWORD='dummy')
    @patch('main.smtplib.SMTP_SSL')
    def test_network_failure(self,smtp):
        smtp.return_value.__enter__.return_value.send_message.side_effect=OSError()
        with self.assertRaises(OSError):
            self.send(live=True)
        self.assertFalse(self.send())
        self.assertFalse(self.send(8))

    @patch('main.build_opener')
    @patch.dict(os.environ,FEED_URL='https://example.org/posts',FEED_TOKEN='dummy')
    def test_feed(self,opener):
        api=opener.return_value.open
        api.return_value.__enter__.return_value.read.return_value=json.dumps([self.row]).encode()
        self.assertEqual(fetch(self.now),[self.row])
        self.assertEqual(api.call_args.args[0].full_url.count('keyword='),7)

    def test_export(self):
        with tempfile.TemporaryDirectory() as folder:
            root=Path(folder)
            report(root,[['=2+2','<script>']],self.db)
            self.assertIn("'=2+2",(root/'recruiters.csv').read_text())
            self.assertNotIn('<script>',(root/'analytics_report.html').read_text())
