//投票显示=================
var VOTE_NAMED_ENTITIES = {
    amp: '&',
    lt: '<',
    gt: '>',
    quot: '"',
    apos: "'",
    nbsp: '\u00A0',
    hellip: '\u2026',
    mdash: '\u2014',
    ndash: '\u2013',
    ldquo: '\u201C',
    rdquo: '\u201D',
    lsquo: '\u2018',
    rsquo: '\u2019',
    middot: '\u00B7',
    bull: '\u2022',
    copy: '\u00A9',
    reg: '\u00AE',
    trade: '\u2122',
    times: '\u00D7',
    divide: '\u00F7',
    plusmn: '\u00B1'
};

function decodeCodePoint(codePoint, ngaDoubleEncoded) {
    if (codePoint === null || codePoint < 0 || codePoint > 0x10FFFF) {
        return null;
    }
    if (codePoint >= 0xD800 && codePoint <= 0xDFFF) {
        return null;
    }
    if (ngaDoubleEncoded && (codePoint <= 127 || (codePoint >= 19968 && codePoint <= 40869))) {
        return null;
    }
    return String.fromCodePoint(codePoint);
}

function parseNumericEntity(entity) {
    if (/^#x[0-9a-fA-F]+$/i.test(entity)) {
        return parseInt(entity.slice(2), 16);
    }
    if (/^#[0-9]+$/.test(entity)) {
        return parseInt(entity.slice(1), 10);
    }
    return null;
}

function decodeHtmlEntities(text) {
    if (typeof text !== 'string' || text.indexOf('&') === -1) {
        return typeof text === 'string' ? text : '';
    }
    return text.replace(/&(?:amp;(#(?:x[0-9a-fA-F]+|[0-9]+))|([a-zA-Z]+|#(?:x[0-9a-fA-F]+|[0-9]+)));/g, function (match, doubleNumeric, entity) {
        if (doubleNumeric) {
            var doubleDecoded = decodeCodePoint(parseNumericEntity(doubleNumeric), true);
            return doubleDecoded !== null ? doubleDecoded : '&' + doubleNumeric + ';';
        }
        var lower = entity.toLowerCase();
        if (Object.prototype.hasOwnProperty.call(VOTE_NAMED_ENTITIES, lower)) {
            return VOTE_NAMED_ENTITIES[lower];
        }
        var decoded = decodeCodePoint(parseNumericEntity(entity), false);
        return decoded !== null ? decoded : match;
    });
}

function parseStrictInt(value, fallback) {
    if (typeof value === 'number') {
        return isFinite(value) && Math.floor(value) === value ? value : fallback;
    }
    if (typeof value !== 'string') {
        return fallback;
    }
    var trimmed = value.trim();
    if (!/^-?\d+$/.test(trimmed)) {
        return fallback;
    }
    var parsed = parseInt(trimmed, 10);
    return isFinite(parsed) ? parsed : fallback;
}

function parsePositiveIntKey(key) {
    if (typeof key !== 'string' || !/^[1-9]\d*$/.test(key)) {
        return null;
    }
    var parsed = parseInt(key, 10);
    return isFinite(parsed) && parsed > 0 ? String(parsed) : null;
}

function vote(tid, rawVote) {
    var container = document.getElementById('votec');
    if (!container) {
        return;
    }
    container.textContent = '';

    if (typeof rawVote !== 'string' || !rawVote.trim()) {
        return;
    }

    var safeTid = parseStrictInt(tid, 0);
    var parts = rawVote.split('~');
    if (parts.length < 2) {
        return;
    }

    var map = Object.create(null);
    var optionKeys = [];
    for (var i = 0; i + 1 < parts.length; i += 2) {
        var rawKey = parts[i];
        map[rawKey] = parts[i + 1];
        var validKey = parsePositiveIntKey(rawKey);
        if (validKey !== null && optionKeys.indexOf(validKey) === -1) {
            optionKeys.push(validKey);
        }
    }

    if (optionKeys.length === 0) {
        return;
    }

    var pollType = parseStrictInt(map.type, 0);
    var isBet = pollType === 1;
    var parsedMaxSelect = parseStrictInt(map.max_select, 1);
    var maxSelect = parsedMaxSelect > 0 ? parsedMaxSelect : 1;
    var minBet = parseStrictInt(map.min, null);
    var maxBet = parseStrictInt(map.max, null);
    var endTime = parseStrictInt(map.end, null);
    var doneValue = typeof map.done === 'string' && map.done.trim().length > 0 ? map.done.trim() : null;
    var doneIds = doneValue ? doneValue.split(',') : [];

    var inputType = maxSelect > 1 ? 'checkbox' : 'radio';
    var sum = 0;
    var vsum = 0;
    var usum = 0;
    var options = [];

    for (var idx = 0; idx < optionKeys.length; idx++) {
        var key = optionKeys[idx];
        var statsRaw = typeof map['_' + key] === 'string' ? map['_' + key].split(',') : [];
        var voteCount = parseStrictInt(statsRaw[0], 0);
        var betAmount = parseStrictInt(statsRaw[1], 0);
        var userCount = parseStrictInt(statsRaw[2], 0);
        if (voteCount < 0) {
            voteCount = 0;
        }
        if (betAmount < 0) {
            betAmount = 0;
        }
        if (userCount > 0) {
            usum = userCount;
        }
        sum += voteCount;
        if (betAmount > 0) {
            vsum += betAmount;
        }
        options.push({
            key: key,
            label: decodeHtmlEntities(map[key]),
            count: voteCount,
            bet: betAmount
        });
    }

    var active = true;
    if (endTime !== null && endTime < Math.round(Date.now() / 1000)) {
        active = false;
    }

    var wrapper = document.createElement('div');
    var heading = document.createElement('h4');
    heading.className = 'silver';
    heading.textContent = isBet ? '投注(输入框中只能输入数字哦)' : '投票';
    wrapper.appendChild(heading);

    var table = document.createElement('table');
    table.id = 'vote' + Math.random();
    var tbody = document.createElement('tbody');
    table.appendChild(tbody);

    for (var j = 0; j < options.length; j++) {
        var opt = options[j];
        var tr = document.createElement('tr');

        var tdLabel = document.createElement('td');
        tdLabel.textContent = opt.label;
        tr.appendChild(tdLabel);

        if (active) {
            var tdInput = document.createElement('td');
            var input = document.createElement('input');
            if (isBet) {
                input.name = opt.key;
                input.value = '';
                input.title = '如投注此项则在此填入投注数量';
                input.type = 'number';
                input.style.width = '2em';
            } else {
                input.type = inputType;
                input.name = 'vote' + safeTid;
                input.value = opt.key;
            }
            tdInput.appendChild(input);
            tr.appendChild(tdInput);
        }

        if (!active && isBet && !doneValue) {
            var tdSettle = document.createElement('td');
            var settleInput = document.createElement('input');
            settleInput.type = inputType;
            settleInput.name = 'vote' + safeTid;
            settleInput.value = opt.key;
            tdSettle.appendChild(settleInput);
            tr.appendChild(tdSettle);
        }

        if (doneValue) {
            var tdDone = document.createElement('td');
            if (doneIds.indexOf(opt.key) !== -1) {
                var winBadge = document.createElement('b');
                winBadge.className = 'red';
                winBadge.textContent = '胜出';
                tdDone.appendChild(winBadge);
            }
            tr.appendChild(tdDone);
        }

        var tdCount = document.createElement('td');
        var countBold = document.createElement('b');
        var countPct = sum ? Math.round(opt.count / sum * 10000) / 100 : 0;
        countBold.textContent = opt.count + '人(' + countPct + '%)';
        tdCount.appendChild(countBold);
        tr.appendChild(tdCount);

        if (isBet) {
            var tdBet = document.createElement('td');
            var betBold = document.createElement('b');
            var betPct = vsum ? Math.round(opt.bet / vsum * 10000) / 100 : 0;
            betBold.textContent = '投注' + opt.bet + '(' + betPct + '%)';
            tdBet.appendChild(betBold);
            tr.appendChild(tdBet);
        }

        tbody.appendChild(tr);
    }

    wrapper.appendChild(table);

    var summary = document.createElement('div');
    if (isBet) {
        summary.appendChild(document.createTextNode('投注'));
        var coinLink = document.createElement('a');
        coinLink.href = '#';
        coinLink.className = 'b';
        coinLink.textContent = '铜币';
        coinLink.addEventListener('click', function (e) {
            e.preventDefault();
            alert('10000铜币=100银币=1金币');
        });
        summary.appendChild(coinLink);
        var minText = minBet !== null ? minBet : 0;
        var maxText = maxBet !== null ? maxBet : 0;
        summary.appendChild(document.createTextNode(' 最少' + minText + ' 最多' + maxText + ' 最多投注' + maxSelect + '项'));
    } else {
        summary.appendChild(document.createTextNode('最多选择' + maxSelect + '项'));
    }

    if (usum) {
        summary.appendChild(document.createTextNode(' 共计' + usum + '人'));
    }

    summary.appendChild(document.createTextNode(' 共计' + sum + (isBet ? '次投注' : '票')));

    if (isBet) {
        summary.appendChild(document.createTextNode(' 共计投注' + vsum + '铜币'));
    }

    if (endTime !== null && endTime > 0) {
        summary.appendChild(document.createTextNode(' 结束时间 ' + time2date(endTime, 'Y-m-d H:i')));
    }

    if (active) {
        summary.appendChild(document.createElement('br'));
        var submitBtn = document.createElement('button');
        submitBtn.type = 'button';
        submitBtn.textContent = isBet ? '投注' : '投票';
        submitBtn.addEventListener('click', function () {
            submit(pollType, maxSelect, minBet, maxBet);
        });
        summary.appendChild(submitBtn);
        summary.appendChild(document.createTextNode(' '));
    }

    if (!active && isBet && !doneValue) {
        summary.appendChild(document.createElement('br'));
        var settleBtn = document.createElement('button');
        settleBtn.type = 'button';
        settleBtn.textContent = '结算';
        settleBtn.addEventListener('click', function () {
            submitSettle();
        });
        summary.appendChild(settleBtn);
        summary.appendChild(document.createTextNode(' (勾选判定为"赢"的选项)'));
    }

    wrapper.appendChild(summary);
    container.appendChild(wrapper);
}//fe


function time2date(t, f) {
    if (!t)
        return '';
    if (!this._time2date_date)
        this._time2date_date = new Date;
    var y = this._time2date_date;
    y.setTime(t * 1000);
    if (!f)
        f = 'Y-m-d H:i:s';
    var pad = function (s) {
        s = String(s);
        if (s.length < 2)
            s = '0' + s;
        return s;
    };
    f = f.replace(/([a-zA-Z])/g, function ($0, $1) {
        switch ($1) {
            case 'Y':
                return y.getFullYear();
            case 'y':
                $1 = String(y.getFullYear());
                return $1.substr($1.length - 2);
            case 'm':
                return pad(y.getMonth() + 1);
            case 'd':
                return pad(y.getDate());
            case 'H':
                return pad(y.getHours());
            case 'i':
                return pad(y.getMinutes());
            case 's':
                return pad(y.getSeconds());
            default:
                return $0;
        }
    });
    return f;
}//fe

function submitSettle() {
    if (!confirm('你确认选对了么'))
        return;
    var container = document.getElementById('votec');
    if (!container)
        return;
    var inputs = container.getElementsByTagName('input');
    var selected = [];
    for (var i = 0; i < inputs.length; i++) {
        if (inputs[i].checked && /^[1-9]\d*$/.test(inputs[i].value)) {
            selected.push(inputs[i].value);
        }
    }
    if (selected.length && window.ProxyBridge && typeof window.ProxyBridge.submitSettle === 'function') {
        window.ProxyBridge.submitSettle(selected.join(','));
    }
}//fe

function check(s) {
    var reg = /^[1-9]\d*$|^0$/;
    return reg.test(s);
}

function submit(type, maxSelect, minBet, maxBet) {
    var container = document.getElementById('votec');
    if (!container)
        return false;
    var inputs = container.getElementsByTagName('input');
    var values = [];
    var count = 0;
    for (var i = 0; i < inputs.length; i++) {
        if (type === 1) {
            if (inputs[i].value) {
                count++;
                if (count > maxSelect) {
                    alert('不能投注超过' + maxSelect + '项');
                    return false;
                }
                var z = inputs[i].value.trim();
                if (!check(z)) {
                    inputs[i].value = '';
                    alert('输入的内容只能是首位非0的数字');
                    return false;
                }
                var amount = parseInt(z, 10);
                if (minBet !== null && amount < minBet) {
                    alert('超过最小值');
                    return false;
                }
                if (maxBet !== null && amount > maxBet) {
                    alert('超过最大值');
                    return false;
                }
                values.push(inputs[i].name);
                values.push(z);
            }
        } else {
            if (inputs[i].checked && /^[1-9]\d*$/.test(inputs[i].value)) {
                count++;
                if (count > maxSelect) {
                    alert('不能投注超过' + maxSelect + '项');
                    return false;
                }
                values.push(inputs[i].value);
            }
        }
    }
    if (values.length) {
        if (window.ProxyBridge && typeof window.ProxyBridge.submitVote === 'function') {
            window.ProxyBridge.submitVote(values.join(','));
        }
    } else {
        alert('至少选择或输入一个内容');
        return false;
    }
}//fe
