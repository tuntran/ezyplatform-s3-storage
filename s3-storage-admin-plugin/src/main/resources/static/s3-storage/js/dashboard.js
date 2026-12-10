var smAdmin = window.smAdmin || {};

smAdmin.SVG_NS = "http://www.w3.org/2000/svg";

smAdmin.ORDER_STATUS_COLORS = {
    paid: "success",
    processing: "info",
    pending: "warning",
    shipped: "primary",
    refunded: "secondary",
    cancelled: "danger"
};

smAdmin.PAYMENT_METHOD_ICONS = {
    card: "far fa-credit-card",
    bank: "fas fa-university",
    cod: "fas fa-money-bill-wave"
};

smAdmin.PLAN_COLORS = {
    Starter: "secondary",
    Pro: "primary",
    Team: "info"
};

smAdmin.MOCK = {
    serverCapacity: 2000,
    serverUptime: {days: 3, hours: 14},
    playersDelta: 6.4,
    playersNoise: [18, -12, 25, -8, 14, -20, 9, 30, -15, 22, -6, 11, -24, 16, 7, -18, 27, -9, 13, 35, -11, 20, -14, 8],
    revenue: [
        {usd: 912.4, orders: 31},
        {usd: 1068.9, orders: 37},
        {usd: 845.2, orders: 29},
        {usd: 1243.75, orders: 44},
        {usd: 1620.3, orders: 55},
        {usd: 1396.1, orders: 47},
        {usd: 1584.6, orders: 53}
    ],
    traffic: [
        {section: "game", visits: 12480},
        {section: "shop", visits: 8930},
        {section: "blog", visits: 6870},
        {section: "landing", visits: 4620}
    ],
    posts: {published: 128, thisWeek: 5},
    signups: {today: 37, yesterday: 40},
    orders: [
        {id: "MS-10428", customer: "Linh Tran", items: "Cosmo Plush Toy x2", usd: 58, payment: "card", status: "paid", minutesAgo: 4},
        {id: "MS-10427", customer: "Marco Rossi", items: "Galaxy Hoodie", usd: 52, payment: "bank", status: "processing", minutesAgo: 18},
        {id: "MS-10426", customer: "Aiko Tanaka", items: "Space Monkey Mug x2", usd: 32.99, payment: "cod", status: "pending", minutesAgo: 36},
        {id: "MS-10425", customer: "Daniel Kim", items: "Astro Cap, Sticker Pack", usd: 29.99, payment: "card", status: "shipped", minutesAgo: 60},
        {id: "MS-10424", customer: "Sofia Garcia", items: "Phone Case", usd: 26.99, payment: "card", status: "refunded", minutesAgo: 120},
        {id: "MS-10423", customer: "Minh Nguyen", items: "Orbit Tote Bag", usd: 22.99, payment: "cod", status: "cancelled", minutesAgo: 180}
    ],
    players: [
        {name: "CosmoKing", avatar: "monkey-victory.png", level: 58, guild: "Banana Brigade"},
        {name: "NovaNana", avatar: "monkey-cheer.png", level: 55, guild: "Orbit Rangers"},
        {name: "RocketRiri", avatar: "monkey-confident.png", level: 52, guild: "Banana Brigade"},
        {name: "Stardust_Leo", avatar: "monkey-happy.png", level: 49, guild: "Lunar Lions"},
        {name: "MeteorMia", avatar: "monkey-surprised.png", level: 47, guild: "Orbit Rangers"},
        {name: "KrakenSlayer", avatar: "monkey-angry.png", level: 45, guild: "Lunar Lions"}
    ],
    signupList: [
        {name: "Hana Sato", email: "hana.sato@example.com", plan: "Pro", source: "hero_cta", minutesAgo: 6},
        {name: "Lucas Martin", email: "lucas.martin@example.com", plan: "Starter", source: "pricing_table", minutesAgo: 22},
        {name: "Priya Patel", email: "priya.patel@example.com", plan: "Team", source: "pricing_table", minutesAgo: 48},
        {name: "Tom Becker", email: "tom.becker@example.com", plan: "Starter", source: "footer_form", minutesAgo: 60},
        {name: "Mai Nguyen", email: "mai.nguyen@example.com", plan: "Pro", source: "hero_cta", minutesAgo: 120},
        {name: "Omar Haddad", email: "omar.haddad@example.com", plan: "Starter", source: "testimonials", minutesAgo: 180}
    ]
};

smAdmin.percentChange = function (current, previous) {
    return previous ? (current - previous) / previous * 100 : 0;
};

smAdmin.deltaHtml = function (delta, period) {
    var direction = delta >= 0 ? "up" : "down";
    var sign = delta >= 0 ? "+" : "-";
    return `<i class="fas fa-arrow-${direction}"></i> ${sign}${Math.abs(delta).toFixed(1)}% ${smAdmin.escapeHtml(period)}`;
};

smAdmin.formatTimeAgo = function (minutes) {
    if (minutes < 60) {
        return smAdmin.msg("minutes_ago", minutes);
    }
    var hours = Math.round(minutes / 60);
    return hours === 1
        ? smAdmin.msg("one_hour_ago")
        : smAdmin.msg("hours_ago", hours);
};

smAdmin.isSectionEnabled = function (key) {
    return smAdmin.settings.sections[key] !== false;
};

smAdmin.getHomePageLabel = function (homePage) {
    var section = smAdmin.findSection(homePage);
    if (!section || !smAdmin.isSectionEnabled(section.key)) {
        return smAdmin.msg("demo_hub");
    }
    return smAdmin.getSectionName(section.key) + " (" + smAdmin.getSectionProduct(section.key) + ")";
};

smAdmin.svg = function (tag, attributes, text) {
    var element = document.createElementNS(smAdmin.SVG_NS, tag);
    Object.keys(attributes || {}).forEach(function (key) {
        element.setAttribute(key, attributes[key]);
    });
    if (text !== undefined) {
        element.textContent = text;
    }
    return element;
};

smAdmin.niceScale = function (maxValue, tickCount) {
    var safeMax = maxValue > 0 ? maxValue : 1;
    var rough = safeMax / tickCount;
    var power = Math.pow(10, Math.floor(Math.log(rough) / Math.LN10));
    var multipliers = [1, 2, 2.5, 5, 10];
    var step = power * 10;
    for (var i = 0; i < multipliers.length; i++) {
        if (multipliers[i] * power >= rough) {
            step = multipliers[i] * power;
            break;
        }
    }
    return {step: step, max: Math.ceil(safeMax / step) * step};
};

smAdmin.roundedBarPath = function (x, y, width, height, radius, horizontal) {
    if (width <= 0 || height <= 0) {
        return "";
    }
    var r = Math.min(radius, horizontal ? width : height, horizontal ? height / 2 : width / 2);
    if (horizontal) {
        return [
            "M", x, y,
            "H", x + width - r,
            "A", r, r, 0, 0, 1, x + width, y + r,
            "V", y + height - r,
            "A", r, r, 0, 0, 1, x + width - r, y + height,
            "H", x,
            "Z"
        ].join(" ");
    }
    return [
        "M", x, y + height,
        "V", y + r,
        "A", r, r, 0, 0, 1, x + r, y,
        "H", x + width - r,
        "A", r, r, 0, 0, 1, x + width, y + r,
        "V", y + height,
        "Z"
    ].join(" ");
};

smAdmin.prepareChart = function (element, width, height, label) {
    $(element).children("svg").remove();
    element.classList.remove("is-hovering");
    var tooltip = element.querySelector(".sm-chart-tooltip");
    if (!tooltip) {
        tooltip = document.createElement("div");
        tooltip.className = "sm-chart-tooltip";
        tooltip.setAttribute("aria-live", "polite");
        element.appendChild(tooltip);
    }
    tooltip.classList.remove("is-visible");
    var svg = smAdmin.svg("svg", {
        width: width,
        height: height,
        viewBox: "0 0 " + width + " " + height,
        role: "img",
        tabindex: "0",
        "aria-label": label
    });
    element.insertBefore(svg, tooltip);
    element.smRenderedWidth = width;
    return {svg: svg, tooltip: tooltip};
};

smAdmin.fillTooltip = function (tooltip, info) {
    tooltip.textContent = "";
    var value = document.createElement("span");
    value.className = "sm-chart-tooltip-value";
    value.textContent = info.value;
    var label = document.createElement("span");
    label.className = "sm-chart-tooltip-label";
    var key = document.createElement("span");
    key.className = "sm-chart-key" + (info.off ? " is-off" : "");
    label.appendChild(key);
    label.appendChild(document.createTextNode(info.label));
    tooltip.appendChild(value);
    tooltip.appendChild(label);
};

smAdmin.positionTooltip = function (element, tooltip, x, y) {
    tooltip.classList.add("is-visible");
    var width = tooltip.offsetWidth;
    var height = tooltip.offsetHeight;
    var left = x + 14;
    if (left + width > element.clientWidth) {
        left = x - width - 14;
    }
    var top = y - height - 10;
    if (top < 0) {
        top = y + 14;
    }
    tooltip.style.left = Math.max(0, left) + "px";
    tooltip.style.top = top + "px";
};

smAdmin.bindChartHover = function (element, chart, handlers) {
    var activeIndex = -1;
    var showAt = function (index) {
        var safeIndex = Math.max(0, Math.min(handlers.count - 1, index));
        activeIndex = safeIndex;
        var info = handlers.show(safeIndex);
        smAdmin.fillTooltip(chart.tooltip, info);
        smAdmin.positionTooltip(element, chart.tooltip, info.x, info.y);
        element.classList.add("is-hovering");
    };
    var hide = function () {
        activeIndex = -1;
        handlers.hide();
        chart.tooltip.classList.remove("is-visible");
        element.classList.remove("is-hovering");
    };
    var onPointer = function (event) {
        var rect = chart.svg.getBoundingClientRect();
        var index = handlers.indexAt(event.clientX - rect.left, event.clientY - rect.top);
        if (index !== activeIndex) {
            showAt(index);
        }
    };
    chart.svg.addEventListener("pointermove", onPointer);
    chart.svg.addEventListener("pointerdown", onPointer);
    chart.svg.addEventListener("pointerleave", hide);
    chart.svg.addEventListener("blur", hide);
    chart.svg.addEventListener("focus", function () {
        showAt(activeIndex < 0 ? handlers.count - 1 : activeIndex);
    });
    chart.svg.addEventListener("keydown", function (event) {
        var moves = {ArrowLeft: -1, ArrowUp: -1, ArrowRight: 1, ArrowDown: 1};
        if (moves[event.key]) {
            event.preventDefault();
            showAt((activeIndex < 0 ? handlers.count - 1 : activeIndex) + moves[event.key]);
        } else if (event.key === "Home") {
            event.preventDefault();
            showAt(0);
        } else if (event.key === "End") {
            event.preventDefault();
            showAt(handlers.count - 1);
        } else if (event.key === "Escape") {
            hide();
        }
    });
};

smAdmin.drawLineChart = function (element, points, options) {
    var width = element.clientWidth;
    if (!width || !points.length) {
        return;
    }
    var height = options.height;
    var margin = {top: 28, right: 16, bottom: 30, left: 44};
    var plotWidth = width - margin.left - margin.right;
    var plotHeight = height - margin.top - margin.bottom;
    var values = points.map(function (point) {
        return point.value;
    });
    var maxValue = Math.max.apply(null, values);
    var scale = smAdmin.niceScale(maxValue, 4);
    var lastIndex = points.length - 1;
    var x = function (index) {
        return margin.left + (lastIndex ? index * plotWidth / lastIndex : plotWidth / 2);
    };
    var y = function (value) {
        return margin.top + plotHeight - value / scale.max * plotHeight;
    };
    var chart = smAdmin.prepareChart(element, width, height, options.label);
    var svg = chart.svg;

    for (var tick = 0; tick * scale.step <= scale.max + 1e-9; tick++) {
        var tickValue = tick * scale.step;
        var tickY = Math.round(y(tickValue)) + 0.5;
        svg.appendChild(smAdmin.svg("line", {
            class: tick === 0 ? "sm-chart-baseline" : "sm-chart-grid",
            x1: margin.left,
            x2: width - margin.right,
            y1: tickY,
            y2: tickY
        }));
        svg.appendChild(smAdmin.svg("text", {
            class: "sm-chart-tick",
            x: margin.left - 8,
            y: tickY,
            dy: "0.32em",
            "text-anchor": "end"
        }, smAdmin.formatCompact(tickValue)));
    }

    points.forEach(function (point, index) {
        if ((lastIndex - index) % options.xTickEvery !== 0) {
            return;
        }
        svg.appendChild(smAdmin.svg("text", {
            class: "sm-chart-tick",
            x: x(index),
            y: height - margin.bottom + 18,
            "text-anchor": index === lastIndex ? "end" : "middle"
        }, point.tick));
    });

    var line = points.map(function (point, index) {
        return (index ? "L" : "M") + x(index).toFixed(1) + " " + y(point.value).toFixed(1);
    }).join(" ");
    var area = line
        + " L" + x(lastIndex).toFixed(1) + " " + y(0).toFixed(1)
        + " L" + x(0).toFixed(1) + " " + y(0).toFixed(1) + " Z";
    svg.appendChild(smAdmin.svg("path", {class: "sm-chart-area", d: area}));
    svg.appendChild(smAdmin.svg("path", {class: "sm-chart-line", d: line}));

    var peakIndex = values.indexOf(maxValue);
    if (lastIndex - peakIndex > 3) {
        svg.appendChild(smAdmin.svg("circle", {
            class: "sm-chart-dot",
            cx: x(peakIndex),
            cy: y(maxValue),
            r: 4
        }));
        svg.appendChild(smAdmin.svg("text", {
            class: "sm-chart-value",
            x: Math.min(Math.max(x(peakIndex), margin.left + 30), width - margin.right - 30),
            y: y(maxValue) - 10,
            "text-anchor": "middle"
        }, options.peakLabel(points[peakIndex])));
    }
    svg.appendChild(smAdmin.svg("circle", {
        class: "sm-chart-dot",
        cx: x(lastIndex),
        cy: y(points[lastIndex].value),
        r: 4
    }));
    svg.appendChild(smAdmin.svg("text", {
        class: "sm-chart-value",
        x: x(lastIndex) - 8,
        y: y(points[lastIndex].value) - 10,
        "text-anchor": "end"
    }, options.endLabel(points[lastIndex])));

    var crosshair = smAdmin.svg("line", {
        class: "sm-chart-crosshair",
        y1: margin.top,
        y2: margin.top + plotHeight,
        visibility: "hidden"
    });
    var hoverDot = smAdmin.svg("circle", {class: "sm-chart-dot", r: 5, visibility: "hidden"});
    svg.appendChild(crosshair);
    svg.appendChild(hoverDot);
    svg.appendChild(smAdmin.svg("rect", {class: "sm-chart-hit", x: 0, y: 0, width: width, height: height}));

    smAdmin.bindChartHover(element, chart, {
        count: points.length,
        indexAt: function (pointerX) {
            return Math.round((pointerX - margin.left) / plotWidth * lastIndex);
        },
        show: function (index) {
            var cx = x(index);
            var cy = y(points[index].value);
            crosshair.setAttribute("x1", cx);
            crosshair.setAttribute("x2", cx);
            crosshair.setAttribute("visibility", "visible");
            hoverDot.setAttribute("cx", cx);
            hoverDot.setAttribute("cy", cy);
            hoverDot.setAttribute("visibility", "visible");
            return {
                x: cx,
                y: cy,
                value: options.formatValue(points[index]),
                label: options.formatLabel(points[index])
            };
        },
        hide: function () {
            crosshair.setAttribute("visibility", "hidden");
            hoverDot.setAttribute("visibility", "hidden");
        }
    });
};

smAdmin.drawColumnChart = function (element, items, options) {
    var width = element.clientWidth;
    if (!width || !items.length) {
        return;
    }
    var height = options.height;
    var margin = {top: 26, right: 8, bottom: 30, left: 52};
    var plotWidth = width - margin.left - margin.right;
    var plotHeight = height - margin.top - margin.bottom;
    var band = plotWidth / items.length;
    var barWidth = Math.min(24, band * 0.6);
    var maxValue = Math.max.apply(null, items.map(function (item) {
        return item.value;
    }));
    var scale = smAdmin.niceScale(maxValue, 4);
    var y = function (value) {
        return margin.top + plotHeight - value / scale.max * plotHeight;
    };
    var centerX = function (index) {
        return margin.left + band * index + band / 2;
    };
    var chart = smAdmin.prepareChart(element, width, height, options.label);
    var svg = chart.svg;

    for (var tick = 1; tick * scale.step <= scale.max + 1e-9; tick++) {
        var tickY = Math.round(y(tick * scale.step)) + 0.5;
        svg.appendChild(smAdmin.svg("line", {
            class: "sm-chart-grid",
            x1: margin.left,
            x2: width - margin.right,
            y1: tickY,
            y2: tickY
        }));
        svg.appendChild(smAdmin.svg("text", {
            class: "sm-chart-tick",
            x: margin.left - 8,
            y: tickY,
            dy: "0.32em",
            "text-anchor": "end"
        }, options.formatTick(tick * scale.step)));
    }

    var bars = items.map(function (item, index) {
        var barTop = y(item.value);
        var bar = smAdmin.svg("path", {
            class: "sm-chart-bar",
            d: smAdmin.roundedBarPath(centerX(index) - barWidth / 2, barTop, barWidth, margin.top + plotHeight - barTop, 4)
        });
        svg.appendChild(bar);
        svg.appendChild(smAdmin.svg("text", {
            class: "sm-chart-tick",
            x: centerX(index),
            y: height - margin.bottom + 18,
            "text-anchor": "middle"
        }, item.label));
        if (options.labelIndexes.indexOf(index) >= 0) {
            svg.appendChild(smAdmin.svg("text", {
                class: "sm-chart-value",
                x: centerX(index),
                y: barTop - 8,
                "text-anchor": "middle"
            }, options.formatValueLabel(item)));
        }
        return bar;
    });

    var baselineY = Math.round(y(0)) + 0.5;
    svg.appendChild(smAdmin.svg("line", {
        class: "sm-chart-baseline",
        x1: margin.left,
        x2: width - margin.right,
        y1: baselineY,
        y2: baselineY
    }));
    svg.appendChild(smAdmin.svg("rect", {class: "sm-chart-hit", x: 0, y: 0, width: width, height: height}));

    smAdmin.bindChartHover(element, chart, {
        count: items.length,
        indexAt: function (pointerX) {
            return Math.floor((pointerX - margin.left) / band);
        },
        show: function (index) {
            bars.forEach(function (bar, barIndex) {
                bar.classList.toggle("is-active", barIndex === index);
            });
            return {
                x: centerX(index),
                y: y(items[index].value),
                value: options.formatValue(items[index]),
                label: options.formatLabel(items[index])
            };
        },
        hide: function () {
            bars.forEach(function (bar) {
                bar.classList.remove("is-active");
            });
        }
    });
};

smAdmin.drawBarChart = function (element, items, options) {
    var width = element.clientWidth;
    if (!width || !items.length) {
        return;
    }
    var rowHeight = 46;
    var barHeight = 20;
    var margin = {top: 4, right: 64, bottom: 4, left: 104};
    var height = margin.top + margin.bottom + rowHeight * items.length;
    var plotWidth = Math.max(40, width - margin.left - margin.right);
    var maxValue = Math.max.apply(null, items.map(function (item) {
        return item.value;
    })) || 1;
    var barLength = function (value) {
        return value / maxValue * plotWidth;
    };
    var centerY = function (index) {
        return margin.top + rowHeight * index + rowHeight / 2;
    };
    var chart = smAdmin.prepareChart(element, width, height, options.label);
    var svg = chart.svg;

    var bars = items.map(function (item, index) {
        var cy = centerY(index);
        var category = smAdmin.svg("text", {
            class: "sm-chart-category",
            x: 0,
            y: cy - (item.note ? 7 : 0),
            dy: "0.32em"
        }, item.label);
        svg.appendChild(category);
        if (item.note) {
            svg.appendChild(smAdmin.svg("text", {
                class: "sm-chart-tick",
                x: 0,
                y: cy + 9,
                dy: "0.32em"
            }, item.note));
        }
        var bar = smAdmin.svg("path", {
            class: "sm-chart-bar" + (item.off ? " is-off" : ""),
            d: smAdmin.roundedBarPath(margin.left, cy - barHeight / 2, barLength(item.value), barHeight, 4, true)
        });
        svg.appendChild(bar);
        svg.appendChild(smAdmin.svg("text", {
            class: "sm-chart-value",
            x: margin.left + barLength(item.value) + 8,
            y: cy,
            dy: "0.32em"
        }, options.formatValueLabel(item)));
        return bar;
    });

    var baselineX = margin.left - 0.5;
    svg.appendChild(smAdmin.svg("line", {
        class: "sm-chart-baseline",
        x1: baselineX,
        x2: baselineX,
        y1: margin.top + 6,
        y2: height - margin.bottom - 6
    }));
    svg.appendChild(smAdmin.svg("rect", {class: "sm-chart-hit", x: 0, y: 0, width: width, height: height}));

    smAdmin.bindChartHover(element, chart, {
        count: items.length,
        indexAt: function (pointerX, pointerY) {
            return Math.floor((pointerY - margin.top) / rowHeight);
        },
        show: function (index) {
            bars.forEach(function (bar, barIndex) {
                bar.classList.toggle("is-active", barIndex === index);
            });
            return {
                x: margin.left + barLength(items[index].value),
                y: centerY(index) - barHeight / 2,
                value: options.formatValue(items[index]),
                label: options.formatLabel(items[index]),
                off: items[index].off
            };
        },
        hide: function () {
            bars.forEach(function (bar) {
                bar.classList.remove("is-active");
            });
        }
    });
};

smAdmin.renderChartTable = function (tableId, headers, rows) {
    var headHtml = headers.map(function (header, index) {
        return `<th class="${index ? "text-right" : ""}">${smAdmin.escapeHtml(header)}</th>`;
    }).join("");
    var bodyHtml = rows.map(function (row) {
        var cells = row.map(function (cell, index) {
            return `<td class="${index ? "text-right" : ""}">${smAdmin.escapeHtml(cell)}</td>`;
        }).join("");
        return `<tr>${cells}</tr>`;
    }).join("");
    $("#" + tableId).html(`
        <table class="table table-sm table-striped mb-0">
            <thead>
                <tr>${headHtml}</tr>
            </thead>
            <tbody>${bodyHtml}</tbody>
        </table>
        `);
};

smAdmin.bindTableToggles = function () {
    $("[data-sm-table-toggle]").on("click", function () {
        var button = $(this);
        var chartId = button.attr("data-sm-table-toggle");
        var showTable = button.attr("aria-pressed") !== "true";
        $("#" + chartId).toggleClass("d-none", showTable);
        $("#" + chartId + "Table").toggleClass("d-none", !showTable);
        button.attr("aria-pressed", String(showTable));
        button.attr("title", showTable ? smAdmin.msg("show_as_chart") : smAdmin.msg("show_as_table"));
        button.find("i").attr("class", showTable ? "fas fa-chart-bar" : "fas fa-table");
        if (!showTable) {
            smAdmin.renderChart(chartId);
        }
    });
};

smAdmin.buildPlayersSeries = function () {
    var currentHour = new Date().getHours();
    var points = [];
    for (var offset = 23; offset >= 0; offset--) {
        var hour = (currentHour - offset + 24) % 24;
        var wave = Math.cos((hour - 20.5) / 24 * Math.PI * 2);
        var hourLabel = smAdmin.pad(hour) + ":00";
        points.push({
            hour: hourLabel,
            isNow: offset === 0,
            tick: offset === 0 ? smAdmin.msg("now") : hourLabel,
            value: Math.round(660 + 460 * wave + smAdmin.MOCK.playersNoise[hour])
        });
    }
    return points;
};

smAdmin.buildRevenueSeries = function () {
    var dayNames = smAdmin.msg("weekdays_short").split(",");
    var today = new Date();
    var lastIndex = smAdmin.MOCK.revenue.length - 1;
    return smAdmin.MOCK.revenue.map(function (item, index) {
        var date = new Date(today.getFullYear(), today.getMonth(), today.getDate() - (lastIndex - index));
        return {
            label: index === lastIndex ? smAdmin.msg("today") : $.trim(dayNames[date.getDay()] || ""),
            usd: item.usd,
            orders: item.orders
        };
    });
};

smAdmin.initDashboard = function () {
    smAdmin.settings = smAdmin.normalizeSettings(smAdmin.settings);
    smAdmin.players = smAdmin.buildPlayersSeries();
    smAdmin.revenueDays = smAdmin.buildRevenueSeries();
    smAdmin.chartRenderers = {
        smPlayersChart: smAdmin.renderPlayersChart,
        smRevenueChart: smAdmin.renderRevenueChart,
        smTrafficChart: smAdmin.renderTrafficChart
    };
    smAdmin.renderDashboard();
    smAdmin.bindTableToggles();
    smAdmin.observeCharts();
};

smAdmin.renderDashboard = function () {
    smAdmin.renderStats();
    smAdmin.renderSectionStates();
    smAdmin.renderSectionList();
    smAdmin.renderLiveServer();
    smAdmin.renderOrders();
    smAdmin.renderTopPlayers();
    smAdmin.renderSignups();
    Object.keys(smAdmin.chartRenderers).forEach(smAdmin.renderChart);
};

smAdmin.renderChart = function (chartId) {
    var renderer = smAdmin.chartRenderers && smAdmin.chartRenderers[chartId];
    if (renderer) {
        renderer();
    }
};

smAdmin.observeCharts = function () {
    var elements = document.querySelectorAll(".sm-chart");
    if (window.ResizeObserver) {
        var observer = new ResizeObserver(function (entries) {
            entries.forEach(function (entry) {
                var width = Math.round(entry.contentRect.width);
                if (width && width !== entry.target.smRenderedWidth) {
                    smAdmin.renderChart(entry.target.id);
                }
            });
        });
        Array.prototype.forEach.call(elements, function (element) {
            observer.observe(element);
        });
        return;
    }
    var timer = null;
    window.addEventListener("resize", function () {
        clearTimeout(timer);
        timer = setTimeout(function () {
            Array.prototype.forEach.call(elements, function (element) {
                smAdmin.renderChart(element.id);
            });
        }, 150);
    });
};

smAdmin.renderStats = function () {
    var players = smAdmin.players;
    var revenue = smAdmin.revenueDays;
    var today = revenue[revenue.length - 1];
    var yesterday = revenue[revenue.length - 2];
    var revenueToday = today.usd * smAdmin.getCurrency().rate;
    var signups = smAdmin.MOCK.signups;
    var period = smAdmin.msg("vs_yesterday");
    $("#smStatPlayers").text(smAdmin.formatNumber(players[players.length - 1].value));
    $("#smStatPlayersDelta").html(smAdmin.deltaHtml(smAdmin.MOCK.playersDelta, period));
    $("#smStatOrders").text(smAdmin.formatNumber(today.orders));
    $("#smStatOrdersDelta").html(smAdmin.deltaHtml(smAdmin.percentChange(today.orders, yesterday.orders), period));
    $("#smStatRevenue").text(smAdmin.formatCurrencyValue(revenueToday, {
        compact: revenueToday >= 100000,
        decimals: 0
    }));
    $("#smStatRevenueDelta").html(smAdmin.deltaHtml(smAdmin.percentChange(today.usd, yesterday.usd), period));
    $("#smStatPosts").text(smAdmin.formatNumber(smAdmin.MOCK.posts.published));
    $("#smStatPostsDelta").html(`<i class="fas fa-plus"></i> ${smAdmin.escapeHtml(smAdmin.msg("new_this_week", smAdmin.MOCK.posts.thisWeek))}`);
    $("#smStatSignups").text(smAdmin.formatNumber(signups.today));
    $("#smStatSignupsDelta").html(smAdmin.deltaHtml(smAdmin.percentChange(signups.today, signups.yesterday), period));
};

smAdmin.renderSectionStates = function () {
    var badgeText = smAdmin.escapeHtml(smAdmin.msg("section_off"));
    $("[data-sm-section]").each(function () {
        var element = $(this);
        var enabled = smAdmin.isSectionEnabled(element.attr("data-sm-section"));
        element.toggleClass("sm-is-off", !enabled);
        element.find(".sm-off-badge").remove();
        if (enabled) {
            return;
        }
        var title = element.find(".card-title").first();
        if (title.length) {
            title.append(`<span class="badge badge-secondary ml-2 sm-off-badge">${badgeText}</span>`);
        } else {
            element.append(`<span class="badge badge-dark sm-off-badge">${badgeText}</span>`);
        }
    });
};

smAdmin.renderSectionList = function () {
    var settings = smAdmin.settings;
    var html = "";
    smAdmin.SECTIONS.forEach(function (section) {
        var enabled = smAdmin.isSectionEnabled(section.key);
        var homeBadge = settings.homePage === section.key && enabled
            ? `<span class="badge badge-light border ml-1"><i class="fas fa-home mr-1"></i>${smAdmin.escapeHtml(smAdmin.msg("home_page"))}</span>`
            : "";
        var stateBadge = enabled
            ? `<span class="badge badge-success"><i class="fas fa-check-circle mr-1"></i>${smAdmin.escapeHtml(smAdmin.msg("on"))}</span>`
            : `<span class="badge badge-secondary"><i class="fas fa-times-circle mr-1"></i>${smAdmin.escapeHtml(smAdmin.msg("off"))}</span>`;
        html += `
            <li class="d-flex align-items-center sm-section-row ${enabled ? "" : "is-off"}">
                <img src="${smAdmin.IMAGE_DIR}${section.image}" class="sm-section-thumb sm-bg-${section.key}" alt="">
                <div class="flex-grow-1 ml-3">
                    <div class="font-weight-bold">${smAdmin.escapeHtml(smAdmin.getSectionName(section.key))} ${homeBadge}</div>
                    <small class="text-muted">${smAdmin.escapeHtml(smAdmin.getSectionProduct(section.key))}</small>
                </div>
                ${stateBadge}
            </li>
            `;
    });
    $("#smSectionList").html(html);
    var color = smAdmin.isHexColor(settings.primaryColor)
        ? settings.primaryColor
        : smAdmin.DEFAULT_SETTINGS.primaryColor;
    $("#smHomePageLabel").text(smAdmin.getHomePageLabel(settings.homePage));
    $("#smPrimaryColorLabel").html(`<span class="sm-color-dot" style="background: ${color}"></span>${color}`);
    $("#smAnnouncementLabel").html(settings.announcement.enabled
        ? `<i class="fas fa-bullhorn mr-1 text-muted"></i>${smAdmin.escapeHtml(smAdmin.msg("showing"))}`
        : `<i class="fas fa-eye-slash mr-1 text-muted"></i>${smAdmin.escapeHtml(smAdmin.msg("hidden"))}`);
};

smAdmin.renderLiveServer = function () {
    var game = smAdmin.settings.game;
    var enabled = smAdmin.isSectionEnabled("game");
    var online = smAdmin.players[smAdmin.players.length - 1].value;
    var capacity = smAdmin.MOCK.serverCapacity;
    var load = Math.min(100, Math.round(online / capacity * 100));
    var uptime = smAdmin.MOCK.serverUptime;
    $("#smServerName").text(game.serverName || smAdmin.msg("unnamed_server"));
    $("#smServerUrl").text(game.socketUrl || smAdmin.websocketUrl || "-");
    $("#smServerStatus").html(enabled
        ? `<span class="sm-server-dot"></span>${smAdmin.escapeHtml(smAdmin.msg("online"))}`
        : `<span class="sm-server-dot is-off"></span>${smAdmin.escapeHtml(smAdmin.msg("stopped"))}`);
    $("#smServerUptime").text(enabled ? smAdmin.msg("uptime", uptime.days, uptime.hours) : "");
    $("#smServerPlayers").text(enabled
        ? smAdmin.formatNumber(online) + " / " + smAdmin.formatNumber(capacity)
        : "0 / " + smAdmin.formatNumber(capacity));
    $("#smServerLoad")
        .css("width", (enabled ? load : 0) + "%")
        .attr("aria-valuenow", enabled ? load : 0);
    $("#smServerSpeed").text(smAdmin.msg("speed_value", game.moveSpeed));
    $("#smServerMonsters").text(smAdmin.msg("max_monsters_value", game.maxMonsters));
    $("#smServerHp").text(game.monsterHpRate + "%");
    $("#smServerRespawn").text(smAdmin.msg("seconds_value", game.respawnSeconds));
    $("#smServerExp").text(game.expRate + "%");
    $("#smServerGold").text(game.goldRate + "%");
    $("#smServerBots").text(game.maxBots);
    $("#smServerBoss").html(game.bossEnabled
        ? `<i class="fas fa-check-circle text-success mr-1"></i>${smAdmin.escapeHtml(smAdmin.msg("enabled"))}`
        : `<i class="fas fa-times-circle text-muted mr-1"></i>${smAdmin.escapeHtml(smAdmin.msg("disabled"))}`);
};

smAdmin.renderOrders = function () {
    var shopUrl = smAdmin.escapeHtml(smAdmin.webLink("/shop"));
    var html = "";
    smAdmin.MOCK.orders.forEach(function (order) {
        var statusColor = smAdmin.ORDER_STATUS_COLORS[order.status];
        var statusLabel = smAdmin.msg("order_status_" + order.status);
        var paymentIcon = smAdmin.PAYMENT_METHOD_ICONS[order.payment];
        var paymentLabel = smAdmin.msg("payment_" + order.payment);
        html += `
            <tr>
                <td class="align-middle"><a href="${shopUrl}" target="_blank" rel="noopener">#${order.id}</a></td>
                <td class="align-middle">
                    <div>${smAdmin.escapeHtml(order.customer)}</div>
                    <small class="text-muted">${smAdmin.escapeHtml(order.items)}</small>
                </td>
                <td class="align-middle text-right">${smAdmin.formatMoney(order.usd)}</td>
                <td class="align-middle"><i class="${paymentIcon} fa-fw text-muted mr-1"></i>${smAdmin.escapeHtml(paymentLabel)}</td>
                <td class="align-middle"><span class="badge badge-${statusColor}">${smAdmin.escapeHtml(statusLabel)}</span></td>
                <td class="align-middle text-muted">${smAdmin.escapeHtml(smAdmin.formatTimeAgo(order.minutesAgo))}</td>
            </tr>
            `;
    });
    $("#smOrdersBody").html(html);
};

smAdmin.renderTopPlayers = function () {
    var html = "";
    smAdmin.MOCK.players.forEach(function (player, index) {
        var rank = index + 1;
        var rankHtml = rank <= 3
            ? `<i class="fas fa-medal sm-medal-${rank} mr-1"></i>${rank}`
            : `<span class="text-muted pl-3">${rank}</span>`;
        html += `
            <tr>
                <td class="align-middle text-nowrap">${rankHtml}</td>
                <td class="align-middle">
                    <img src="${smAdmin.IMAGE_DIR}${player.avatar}" class="sm-avatar mr-2" alt="">
                    <span class="font-weight-bold">${smAdmin.escapeHtml(player.name)}</span>
                </td>
                <td class="align-middle">${smAdmin.escapeHtml(smAdmin.msg("level_value", player.level))}</td>
                <td class="align-middle">${smAdmin.escapeHtml(player.guild)}</td>
            </tr>
            `;
    });
    $("#smTopPlayersBody").html(html);
    $("#smTopPlayersServer").text(smAdmin.settings.game.serverName);
};

smAdmin.renderSignups = function () {
    var html = "";
    smAdmin.MOCK.signupList.forEach(function (signup) {
        html += `
            <tr>
                <td class="align-middle">
                    <div class="font-weight-bold">${smAdmin.escapeHtml(signup.name)}</div>
                    <small class="text-muted">${smAdmin.escapeHtml(signup.email)}</small>
                </td>
                <td class="align-middle"><span class="badge badge-${smAdmin.PLAN_COLORS[signup.plan]}">${signup.plan}</span></td>
                <td class="align-middle">${smAdmin.escapeHtml(smAdmin.msg("source_" + signup.source))}</td>
                <td class="align-middle text-muted">${smAdmin.escapeHtml(smAdmin.formatTimeAgo(signup.minutesAgo))}</td>
            </tr>
            `;
    });
    $("#smSignupsBody").html(html);
};

smAdmin.renderPlayersChart = function () {
    var points = smAdmin.players;
    var last = points[points.length - 1];
    var peak = points.reduce(function (best, point) {
        return point.value > best.value ? point : best;
    }, points[0]);
    $("#smPlayersNow").text(smAdmin.formatNumber(last.value));
    $("#smPlayersPeak").text(smAdmin.msg("peak_at", smAdmin.formatNumber(peak.value), peak.hour));
    smAdmin.drawLineChart(document.getElementById("smPlayersChart"), points, {
        height: 260,
        xTickEvery: 4,
        label: smAdmin.msg("players_chart_label"),
        formatValue: function (point) {
            return smAdmin.msg("players_value", smAdmin.formatNumber(point.value));
        },
        formatLabel: function (point) {
            return point.isNow
                ? smAdmin.msg("online_now_at", point.hour)
                : smAdmin.msg("online_at", point.hour);
        },
        peakLabel: function (point) {
            return smAdmin.msg("peak_value", smAdmin.formatNumber(point.value));
        },
        endLabel: function (point) {
            return smAdmin.msg("now_value", smAdmin.formatNumber(point.value));
        }
    });
    smAdmin.renderChartTable("smPlayersChartTable", [smAdmin.msg("hour"), smAdmin.msg("players_online")], points.map(function (point) {
        return [point.isNow ? smAdmin.msg("now_label", point.hour) : point.hour, smAdmin.formatNumber(point.value)];
    }));
};

smAdmin.renderRevenueChart = function () {
    var currency = smAdmin.getCurrency();
    var items = smAdmin.revenueDays.map(function (day) {
        return {label: day.label, value: day.usd * currency.rate, orders: day.orders};
    });
    var values = items.map(function (item) {
        return item.value;
    });
    var maxIndex = values.indexOf(Math.max.apply(null, values));
    var lastIndex = items.length - 1;
    var total = values.reduce(function (sum, value) {
        return sum + value;
    }, 0);
    var orders = items.reduce(function (sum, item) {
        return sum + item.orders;
    }, 0);
    $("#smRevenueTotal").text(smAdmin.formatCurrencyValue(total, {compact: total >= 100000, decimals: 0}));
    $("#smRevenueOrders").text(smAdmin.msg("orders_in_7_days", smAdmin.formatNumber(orders)));
    smAdmin.drawColumnChart(document.getElementById("smRevenueChart"), items, {
        height: 230,
        label: smAdmin.msg("revenue_chart_label"),
        labelIndexes: maxIndex === lastIndex ? [lastIndex] : [maxIndex, lastIndex],
        formatTick: function (value) {
            return smAdmin.formatCurrencyValue(value, {compact: true});
        },
        formatValueLabel: function (item) {
            return smAdmin.formatCurrencyValue(item.value, {compact: item.value >= 100000, decimals: 0});
        },
        formatValue: function (item) {
            return smAdmin.formatCurrencyValue(item.value);
        },
        formatLabel: function (item) {
            return smAdmin.msg("day_orders_label", item.label, item.orders);
        }
    });
    smAdmin.renderChartTable("smRevenueChartTable", [smAdmin.msg("day"), smAdmin.msg("orders"), smAdmin.msg("revenue")], items.map(function (item) {
        return [item.label, smAdmin.formatNumber(item.orders), smAdmin.formatCurrencyValue(item.value)];
    }));
};

smAdmin.renderTrafficChart = function () {
    var total = smAdmin.MOCK.traffic.reduce(function (sum, item) {
        return sum + item.visits;
    }, 0);
    var items = smAdmin.MOCK.traffic.map(function (item) {
        var off = !smAdmin.isSectionEnabled(item.section);
        return {
            label: smAdmin.getSectionName(item.section),
            note: off ? smAdmin.msg("section_off") : "",
            value: item.visits,
            share: item.visits / total * 100,
            off: off
        };
    });
    $("#smTrafficTotal").text(smAdmin.formatNumber(total));
    smAdmin.drawBarChart(document.getElementById("smTrafficChart"), items, {
        label: smAdmin.msg("traffic_chart_label"),
        formatValueLabel: function (item) {
            return Math.round(item.share) + "%";
        },
        formatValue: function (item) {
            return smAdmin.msg("visits_value", smAdmin.formatNumber(item.value));
        },
        formatLabel: function (item) {
            var label = smAdmin.msg("traffic_share_label", item.label, item.share.toFixed(1));
            return item.off ? smAdmin.msg("off_label", label) : label;
        }
    });
    smAdmin.renderChartTable("smTrafficChartTable", [smAdmin.msg("section"), smAdmin.msg("visits"), smAdmin.msg("share")], items.map(function (item) {
        return [
            item.off ? smAdmin.msg("off_label", item.label) : item.label,
            smAdmin.formatNumber(item.value),
            item.share.toFixed(1) + "%"
        ];
    }));
};
