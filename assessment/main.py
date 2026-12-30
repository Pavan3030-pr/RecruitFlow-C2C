"""RecruitFlow assessment CLI. Python 3.10+, standard library only."""
import argparse
import csv
import html
import imaplib
import json
import os
import re
import smtplib
import sqlite3
import ssl
import tempfile
import time
from datetime import datetime, timedelta, timezone
from email import message_from_bytes
from email.message import EmailMessage
from email.utils import make_msgid, parseaddr
from pathlib import Path
from urllib.parse import urlencode, urlsplit
from urllib.request import build_opener, HTTPRedirectHandler, Request

TERMS = ['Java Developer', 'C2C', 'Bench', 'Sales', 'W2', 'Full-Time', 'Hotlist']
ADDRESS = re.compile(r"[a-z0-9_.+%-]+@[a-z0-9.-]+\.[a-z]{2,}", re.I)
SKILLS = ['Java', 'Spring Boot', 'PostgreSQL', 'Kafka', 'Docker', 'AWS', 'Redis', 'REST']
UTC = timezone.utc


def demo(now):
    for i, (title, location, age, description) in enumerate([
        ('Java Developer', 'US', 3, 'C2C Spring Boot PostgreSQL'),
        ('Java Backend Developer', 'US', 7, 'C2C REST Kafka'),
        ('Java Developer', 'US', 25, 'C2C Spring Boot'),
        ('Java Developer', 'CA', 4, 'C2C Toronto'),
        ('Java Developer', 'US', 6, 'C2C Bench Sales Hotlist'),
        ('Java Developer', 'US', 5, 'W2 Full-Time only'),
        ('Java QA Engineer', 'US', 1, 'C2C testing'),
        ('Java Developer', 'US', 2, 'C2C AWS'),
    ]):
        yield dict(title=title, country=location, published_at=(now-timedelta(hours=age)).isoformat(),
                   text=description + f' Apply to team{i%7}@example.org',
                   recruiter=f'Team {i%7}', url=f'https://example.org/posts/{i}')


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def fetch(now):
    endpoint = os.environ['FEED_URL']
    url = urlsplit(endpoint)
    if url.scheme != 'https' or not url.hostname or url.username or url.query or url.fragment:
        raise ValueError('Provide a plain HTTPS feed endpoint')
    query = urlencode(dict(keyword=TERMS, country='US', since=(now-timedelta(days=1)).isoformat()), doseq=True)
    request = Request(endpoint+'?'+query, headers={'Authorization': 'Bearer '+os.environ['FEED_TOKEN']})
    with build_opener(NoRedirect).open(request, timeout=20) as response:
        data = response.read(2_000_001)
    if len(data) > 2_000_000:
        raise ValueError('Feed exceeds 2 MB')
    return json.loads(data)


def screen(row, now):
    try:
        title, body, country, timestamp, link, recruiter = (
            row[k].strip() for k in ('title','text','country','published_at','url','recruiter'))
        age = now - datetime.fromisoformat(timestamp.replace('Z','+00:00'))
        if any(ord(c)<32 or ord(c)==127 for c in title+recruiter+link):
            return 'invalid record', ''
        if urlsplit(link).scheme != 'https' or not urlsplit(link).hostname or not recruiter:
            return 'missing source', ''
    except (KeyError, TypeError, AttributeError, ValueError, OverflowError):
        return 'invalid record', ''
    text = (title+' '+body).lower()
    if not timedelta() <= age < timedelta(days=1):
        return 'outside 24h', ''
    if country.upper() not in ('US','USA','UNITED STATES') or re.search(r'\b(india|pune|noida|canada|toronto)\b', text):
        return 'outside US', ''
    if re.search(r'\b(bench|hot[ -]?list|available consultants?|candidate available|marketing my consultant|sales)\b', text):
        return 'marketing', ''
    if not re.search(r'\bjava\b', title, re.I) or not re.search(r'\b(developer|engineer)\b', title, re.I) or re.search(r'\b(qa|test|devops|salesforce|sdet)\b',title,re.I):
        return 'role mismatch', ''
    if not re.search(r'\bc2c\b',text) or re.search(r'\b(no|not|without)\s+c2c|\bc2c\s+(?:is )?not|\bw-?2\b|\bfull[ -]?time\b', text):
        return 'contract', ''
    addresses = set(ADDRESS.findall(body.lower()))
    if len(addresses) != 1 or any(x.startswith('.') or '..' in x or '.@' in x for x in addresses):
        return 'review contact', ''
    return 'eligible', addresses.pop()


def database(path):
    db = sqlite3.connect(path)
    db.row_factory = sqlite3.Row
    db.execute("""CREATE TABLE IF NOT EXISTS history (
        candidate TEXT, contact TEXT, source TEXT, subject TEXT, mid TEXT,
        sent TEXT, follow_id TEXT, replied INTEGER DEFAULT 0, accepted INTEGER DEFAULT 0, role TEXT, recruiter TEXT,
        PRIMARY KEY(candidate,contact))""")
    return db


def sync(db, user, password):
    with imaplib.IMAP4_SSL('imap.gmail.com', 993, ssl_context=ssl.create_default_context(), timeout=20) as box:
        box.login(user, password)
        box.select('INBOX', readonly=True)
        oldest = db.execute('SELECT min(sent) FROM history WHERE replied=0').fetchone()[0]
        if not oldest:
            return
        since = (datetime.fromisoformat(oldest)-timedelta(days=1)).strftime('%d-%b-%Y')
        status, ids = box.search(None, 'SINCE', since)
        if status != 'OK':
            raise RuntimeError('Mailbox search failed')
        for uid in ids[0].split():
            status, parts = box.fetch(uid, '(BODY.PEEK[HEADER.FIELDS (FROM IN-REPLY-TO REFERENCES)])')
            if status != 'OK':
                raise RuntimeError('Incomplete sync')
            msg = message_from_bytes(parts[0][1])
            sender = parseaddr(msg.get('From',''))[1].lower()
            for mid in re.findall('<[^<>]+>', msg.get('References','')+' '+msg.get('In-Reply-To','')):
                db.execute('UPDATE history SET replied=1 WHERE contact=? AND (mid=? OR follow_id=?)',
                           (sender,mid,mid))
        db.commit()


def compose(profile, row, address, sender, original=None):
    msg = EmailMessage()
    msg['To'], msg['From'], msg['Message-ID'] = address, sender, make_msgid()
    matched = [s for s in SKILLS if all(re.search(r'\b'+re.escape(s)+r'\b',t,re.I)
               for t in (row['title']+' '+row['text'], profile['evidence']))][:3]
    values = dict(name=profile['name'], recruiter=row['recruiter'], role=row['title'],
                  skills=', '.join(matched), url=row['url'])
    if original:
        msg['Subject'] = 'Re: '+original['subject']
        msg['References'] = msg['In-Reply-To'] = original['mid']
    else:
        msg['Subject'] = profile['subject'].format(**values)
    msg.set_content(profile['followup' if original else 'body'].format(**values))
    if profile.get('pdf'):
        pdf = Path(profile['pdf']).read_bytes()
        if not pdf.startswith(b'%PDF-') or len(pdf)>5_000_000:
            raise ValueError('Expected a PDF under 5 MB')
        msg.add_attachment(pdf, maintype='application', subtype='pdf', filename='Resume.pdf')
    return msg


def dispatch(db, profile, row, msg, now, follow, live):
    key = (profile['name'],msg['To'])
    with db:
        if follow:
            changed = db.execute("""UPDATE history SET follow_id=? WHERE candidate=? AND contact=?
                AND mid=? AND accepted=1 AND replied=0 AND follow_id IS NULL AND sent<=?""",
                (msg['Message-ID'], *key, msg['In-Reply-To'], (now-timedelta(days=7)).isoformat()))
        else:
            changed = db.execute('INSERT OR IGNORE INTO history VALUES (?,?,?,?,?,?,NULL,0,0,?,?)',
                                 (*key,row['url'],msg['Subject'],msg['Message-ID'],now.isoformat(),row['title'],row['recruiter']))
        if not changed.rowcount:
            return False
    # Reserve before network I/O. An interrupted delivery must be reconciled manually.
    if live:
        with smtplib.SMTP_SSL('smtp.gmail.com',465,context=ssl.create_default_context(),timeout=20) as smtp:
            smtp.login(os.environ['GMAIL_EMAIL'],os.environ['GMAIL_APP_PASSWORD'])
            smtp.send_message(msg)
    if not follow:
        with db:
            db.execute('UPDATE history SET accepted=1 WHERE candidate=? AND contact=?',key)
    return True


def report(root, rows, db):
    def safe(value):
        return "'"+value if isinstance(value,str) and value.lstrip().startswith(('=','+','-','@')) else value
    table = ''
    for name, records in [('recruiters',rows), ('email_sent_history',[list(x) for x in db.execute('SELECT * FROM history')])]:
        headers = ['Role','Decision','Contact','Source','Recruiter'] if name=='recruiters' else ['Candidate','Reserved contact','Source','Subject','Message ID','Reserved at','Follow-up reservation','Replied','Initial accepted or simulated','Role','Recruiter']
        with (root/(name+'.csv')).open('w',newline='') as f:
            csv.writer(f).writerows([[safe(v) for v in r] for r in [headers]+records])
        table += f'<h2>{name} ({len(records)})</h2><table>'
        for record in [headers]+records:
            table += '<tr>'+''.join('<td>'+html.escape(str(v if v is not None else '—'))+'</td>' for v in record)+'</tr>'
        table += '</table>'
    (root/'analytics_report.html').write_text('<meta charset="utf-8"><title>RecruitFlow</title><style>body{background:#101826;color:#fff;font:16px system-ui;margin:4%}h2,tr:first-child{color:#60dec0}td{padding:12px;border-bottom:1px solid #37465a}</style><h1>RecruitFlow / '+root.name+'</h1>'+table)


def run():
    parser = argparse.ArgumentParser()
    source = parser.add_mutually_exclusive_group()
    source.add_argument('--feed',action='store_true')
    source.add_argument('--posts',type=Path)
    parser.add_argument('--profile',type=Path)
    parser.add_argument('--live',action='store_true')
    parser.add_argument('--limit',type=int,default=5)
    args = parser.parse_args()
    if args.live and not (args.profile and (args.feed or args.posts)):
        parser.error('Live requires authorized input and an approved profile')
    os.umask(0o077)
    now = datetime.now(UTC)
    root = Path.home()/'.recruitflow'/('live' if args.live else 'preview')
    root.mkdir(parents=True,exist_ok=True)
    db = database(root/'outreach.db')
    profile = json.loads(args.profile.read_text()) if args.profile else dict(name='Alex Demo',evidence='Java Spring Boot PostgreSQL REST',
        subject='{role} | {name}',body='Hi {recruiter},\nI am interested in your {role} opening. My relevant skills include {skills}.\nRegards,\n{name}',
        followup='Hi {recruiter}, is your {role} opening still available?\n{name}')
    posts = fetch(now) if args.feed else json.loads(args.posts.read_text()) if args.posts else list(demo(now))
    if not isinstance(posts,list):
        parser.error('Expected a JSON array of posts')
    sender = os.environ['GMAIL_EMAIL'] if args.live else 'alex@example.org'
    if args.live:
        if profile.get('consent') is not True or not profile.get('pdf'):
            parser.error('Candidate consent and reviewed resume required')
        sync(db,sender,os.environ['GMAIL_APP_PASSWORD'])
    print('RecruitFlow /', 'LIVE' if args.live else 'PREVIEW ONLY', '\n'+' · '.join(TERMS))
    blocked = {x.lower().strip() for x in profile.get('suppress', [])}
    rows, pending, seen = [], [], set()
    for row in posts:
        reason, address = screen(row,now)
        if reason=='invalid record':
            row = {}
        if address and address in blocked:
            address, reason = '', 'suppressed'
        if address:
            old = db.execute('SELECT * FROM history WHERE candidate=? AND contact=?',(profile['name'],address)).fetchone()
            if address in seen or old:
                reason = 'duplicate'
            else:
                pending.append((row,address,None))
            seen.add(address)
        rows.append([row.get('title',''),reason,address,row.get('url',''),row.get('recruiter','')])
        print(f'{reason:17} {str(rows[-1][0]):26} {address}')
    print(f'\n{len(posts)} reviewed   {len(pending)} new   {len(posts)-len(pending)} skipped')
    # Follow-ups are independent of the discovery window.
    for old in db.execute('SELECT * FROM history WHERE candidate=? AND accepted=1 AND replied=0 AND follow_id IS NULL AND sent<=?',
                          (profile['name'],(now-timedelta(days=7)).isoformat())):
        if old['contact'] in blocked:
            continue
        pending.append((dict(title=old['role'],text='',recruiter=old['recruiter'],url=old['source']),old['contact'],old))
    report(root,rows,db)
    sent = 0
    for row,address,old in pending[:max(0,args.limit)]:
        msg = compose(profile,row,address,sender,old)
        print('\nSource:',row['url'],'\nTo:',address,'\nSubject:',msg['Subject'])
        print(msg.get_body().get_content(), 'Resume:',profile.get('pdf','none'))
        if args.live and input('Type SEND for this message only, Enter to skip: ')!='SEND':
            continue
        if args.live and sent:
            time.sleep(3)
        if dispatch(db,profile,row,msg,now,bool(old),args.live):
            sent += 1
            with tempfile.NamedTemporaryFile(dir=root,suffix='.eml',delete=False) as f:
                f.write(msg.as_bytes())
            print('Accepted by SMTP' if args.live else 'Saved local EML • no email sent')
    report(root,rows,db)
    print('\nReports:',root/'analytics_report.html')


if __name__ == '__main__':
    run()
