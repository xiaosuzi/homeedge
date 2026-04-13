/**
 * HomeEdge Web Vitals Monitor
 * Version: 1.0.0
 * Purpose: Capture and report Core Web Vitals metrics
 */

(function() {
  'use strict';

  const WEB_VITALS_ENDPOINT = '/api/monitor/web-vitals';
  const REPORT_INTERVAL = 5000;
  const BATCH_SIZE = 10;

  const metrics = {
    FCP: [],
    LCP: [],
    CLS: [],
    FID: [],
    INP: [],
    TTFB: [],
    domContentLoaded: [],
    load: []
  };

  let batchBuffer = [];
  let lastReportTime = Date.now();

  function sendToServer(metric) {
    batchBuffer.push(metric);

    if (batchBuffer.length >= BATCH_SIZE || Date.now() - lastReportTime >= REPORT_INTERVAL) {
      flushMetrics();
    }
  }

  function flushMetrics() {
    if (batchBuffer.length === 0) return;

    const metricsToSend = [...batchBuffer];
    batchBuffer = [];
    lastReportTime = Date.now();

    try {
      navigator.sendBeacon(WEB_VITALS_ENDPOINT, JSON.stringify({
        metrics: metricsToSend,
        url: window.location.href,
        userAgent: navigator.userAgent,
        timestamp: new Date().toISOString()
      }));
    } catch (e) {
      console.warn('[WebVitals] Failed to send metrics:', e);
    }
  }

  function getNavigationTiming() {
    const nav = performance.getEntriesByType('navigation')[0];
    if (!nav) return null;

    return {
      type: 'navigation_timing',
      dns: nav.domainLookupEnd - nav.domainLookupStart,
      tcp: nav.connectEnd - nav.connectStart,
      ssl: nav.secureConnectionStart > 0 ? nav.connectEnd - nav.secureConnectionStart : 0,
      ttfb: nav.responseStart - nav.requestStart,
      download: nav.responseEnd - nav.responseStart,
      total: nav.loadEventEnd - nav.startTime
    };
  }

  function getResourceTiming() {
    const resources = performance.getEntriesByType('resource');
    return resources.map(r => ({
      type: 'resource_timing',
      name: r.name,
      duration: r.duration,
      size: r.transferSize || 0,
      dns: r.domainLookupEnd - r.domainLookupStart,
      tcp: r.connectEnd - r.connectStart,
      ttfb: r.responseStart - r.requestStart
    }));
  }

  function observeFCP() {
    if (!('PerformanceObserver' in window)) return;

    try {
      const observer = new PerformanceObserver((list) => {
        const entries = list.getEntries();
        const fcp = entries[entries.length - 1];
        if (fcp) {
          const metric = {
            name: 'FCP',
            value: fcp.startTime,
            rating: fcp.startTime < 1800 ? 'good' : fcp.startTime < 3000 ? 'needs-improvement' : 'poor',
            timestamp: Date.now()
          };
          metrics.FCP.push(metric);
          sendToServer(metric);
        }
      });
      observer.observe({ type: 'paint', buffered: true });
    } catch (e) {
      console.warn('[WebVitals] FCP observation failed:', e);
    }
  }

  function observeLCP() {
    if (!('PerformanceObserver' in window)) return;

    try {
      const observer = new PerformanceObserver((list) => {
        const entries = list.getEntries();
        const lcp = entries[entries.length - 1];
        if (lcp) {
          const metric = {
            name: 'LCP',
            value: lcp.startTime,
            rating: lcp.startTime < 2500 ? 'good' : lcp.startTime < 4000 ? 'needs-improvement' : 'poor',
            element: lcp.element ? lcp.element.tagName : 'unknown',
            timestamp: Date.now()
          };
          metrics.LCP.push(metric);
          sendToServer(metric);
        }
      });
      observer.observe({ type: 'largest-contentful-paint', buffered: true });
    } catch (e) {
      console.warn('[WebVitals] LCP observation failed:', e);
    }
  }

  function observeCLS() {
    if (!('PerformanceObserver' in window)) return;

    let cumulativeLayoutShift = 0;

    try {
      const observer = new PerformanceObserver((list) => {
        const entries = list.getEntries();
        let totalShift = 0;
        let hadRecentInput = false;

        for (const entry of entries) {
          if (entry.hadRecentInput) {
            hadRecentInput = true;
            continue;
          }
          totalShift += entry.value;
        }

        cumulativeLayoutShift = totalShift;

        const metric = {
          name: 'CLS',
          value: totalShift,
          rating: totalShift < 0.1 ? 'good' : totalShift < 0.25 ? 'needs-improvement' : 'poor',
          timestamp: Date.now()
        };
        metrics.CLS.push(metric);
        sendToServer(metric);
      });
      observer.observe({ type: 'layout-shift', buffered: true });
    } catch (e) {
      console.warn('[WebVitals] CLS observation failed:', e);
    }
  }

  function observeFID() {
    if (!('PerformanceObserver' in window)) return;

    try {
      const observer = new PerformanceObserver((list) => {
        const entries = list.getEntries();
        const firstEntry = entries[0];
        if (firstEntry) {
          const metric = {
            name: 'FID',
            value: firstEntry.processingStart - firstEntry.startTime,
            rating: firstEntry.processingStart - firstEntry.startTime < 100 ? 'good' :
                    firstEntry.processingStart - firstEntry.startTime < 300 ? 'needs-improvement' : 'poor',
            eventType: firstEntry.name,
            timestamp: Date.now()
          };
          metrics.FID.push(metric);
          sendToServer(metric);
        }
      });
      observer.observe({ type: 'first-input', buffered: true });
    } catch (e) {
      console.warn('[WebVitals] FID observation failed:', e);
    }
  }

  function observeINP() {
    if (!('PerformanceObserver' in window)) return;

    try {
      const observer = new PerformanceObserver((list) => {
        const entries = list.getEntries();
        const maxEntry = entries.reduce((max, entry) =>
          (entry.duration || 0) > (max.duration || 0) ? entry : max, entries[0]);

        if (maxEntry) {
          const metric = {
            name: 'INP',
            value: maxEntry.duration,
            rating: maxEntry.duration < 200 ? 'good' : maxEntry.duration < 500 ? 'needs-improvement' : 'poor',
            eventType: maxEntry.name,
            timestamp: Date.now()
          };
          metrics.INP.push(metric);
          sendToServer(metric);
        }
      });
      observer.observe({ type: 'event', buffered: true, durationThreshold: 16 });
    } catch (e) {
      console.warn('[WebVitals] INP observation failed:', e);
    }
  }

  function observeNavigationTiming() {
    if (!('PerformanceObserver' in window)) return;

    try {
      const observer = new PerformanceObserver(() => {
        const timing = getNavigationTiming();
        if (timing) {
          sendToServer(timing);
        }
      });
      observer.observe({ type: 'navigation', buffered: true });
    } catch (e) {
      console.warn('[WebVitals] Navigation timing observation failed:', e);
    }
  }

  function captureTimings() {
    window.addEventListener('load', () => {
      setTimeout(() => {
        const navTiming = getNavigationTiming();
        if (navTiming) {
          metrics.domContentLoaded.push({
            name: 'DCL',
            value: performance.timing.domContentLoadedEventEnd - performance.timing.navigationStart,
            timestamp: Date.now()
          });
          metrics.load.push({
            name: 'Load',
            value: performance.timing.loadEventEnd - performance.timing.navigationStart,
            timestamp: Date.now()
          });

          const resourceTimings = getResourceTiming();
          resourceTimings.forEach(r => sendToServer(r));
        }
      }, 0);
    });
  }

  function setupLongTaskObserver() {
    if (!('PerformanceObserver' in window)) return;

    try {
      const observer = new PerformanceObserver((list) => {
        const entries = list.getEntries();
        entries.forEach(entry => {
          sendToServer({
            name: 'LongTask',
            value: entry.duration,
            startTime: entry.startTime,
            attribution: entry.name || 'unknown',
            rating: entry.duration < 50 ? 'good' : entry.duration < 200 ? 'needs-improvement' : 'poor',
            timestamp: Date.now()
          });
        });
      });
      observer.observe({ type: 'longtask', buffered: true });
    } catch (e) {
      console.warn('[WebVitals] Long task observation failed:', e);
    }
  }

  function getMemoryUsage() {
    if (performance.memory) {
      return {
        name: 'Memory',
        usedJSHeapSize: performance.memory.usedJSHeapSize,
        totalJSHeapSize: performance.memory.totalJSHeapSize,
        jsHeapSizeLimit: performance.memory.jsHeapSizeLimit
      };
    }
    return null;
  }

  function getPageStats() {
    return {
      name: 'PageStats',
      domNodes: document.getElementsByTagName('*').length,
      scripts: document.getElementsByTagName('script').length,
      stylesheets: document.getElementsByTagName('link').length,
      images: document.getElementsByTagName('img').length,
      timestamp: Date.now()
    };
  }

  function createPerformancePanel() {
    const panel = document.createElement('div');
    panel.id = 'web-vitals-panel';
    panel.style.cssText = `
      position: fixed;
      bottom: 10px;
      left: 10px;
      background: rgba(0, 0, 0, 0.85);
      color: #0f0;
      font-family: 'Courier New', monospace;
      font-size: 11px;
      padding: 10px;
      border-radius: 5px;
      z-index: 99999;
      max-width: 300px;
      display: none;
    `;

    const toggle = document.createElement('button');
    toggle.textContent = 'Perf';
    toggle.style.cssText = `
      position: fixed;
      bottom: 10px;
      left: 10px;
      background: #333;
      color: #0f0;
      border: 1px solid #0f0;
      border-radius: 3px;
      padding: 5px 10px;
      cursor: pointer;
      z-index: 100000;
    `;

    toggle.addEventListener('click', () => {
      panel.style.display = panel.style.display === 'none' ? 'block' : 'none';
    });

    document.body.appendChild(toggle);

    const updatePanel = () => {
      const navTiming = getNavigationTiming();
      const memory = getMemoryUsage();
      const stats = getPageStats();

      panel.innerHTML = `
        <strong>Web Vitals</strong><br>
        ${metrics.FCP.length ? `FCP: ${metrics.FCP[metrics.FCP.length-1].value.toFixed(0)}ms [${metrics.FCP[metrics.FCP.length-1].rating}]` : 'FCP: -'}<br>
        ${metrics.LCP.length ? `LCP: ${metrics.LCP[metrics.LCP.length-1].value.toFixed(0)}ms [${metrics.LCP[metrics.LCP.length-1].rating}]` : 'LCP: -'}<br>
        ${metrics.CLS.length ? `CLS: ${metrics.CLS[metrics.CLS.length-1].value.toFixed(3)} [${metrics.CLS[metrics.CLS.length-1].rating}]` : 'CLS: -'}<br>
        ${metrics.FID.length ? `FID: ${metrics.FID[metrics.FID.length-1].value.toFixed(0)}ms [${metrics.FID[metrics.FID.length-1].rating}]` : 'FID: -'}<br>
        <br><strong>Navigation</strong><br>
        ${navTiming ? `DNS: ${navTiming.dns.toFixed(0)}ms<br>TCP: ${navTiming.tcp.toFixed(0)}ms<br>TTFB: ${navTiming.ttfb.toFixed(0)}ms` : 'N/A'}<br>
        <br><strong>Resources</strong><br>
        ${stats ? `DOM: ${stats.domNodes}<br>Scripts: ${stats.scripts}` : ''}<br>
        ${memory ? `<br><strong>Memory</strong><br>Heap: ${(memory.usedJSHeapSize/1048576).toFixed(0)}MB` : ''}
      `;
    };

    setInterval(updatePanel, 1000);
    document.body.appendChild(panel);
  }

  function init() {
    observeFCP();
    observeLCP();
    observeCLS();
    observeFID();
    observeINP();
    observeNavigationTiming();
    captureTimings();
    setupLongTaskObserver();

    window.addEventListener('beforeunload', flushMetrics);
    window.addEventListener('visibilitychange', () => {
      if (document.visibilityState === 'hidden') {
        flushMetrics();
      }
    });

    if (window.location.search.includes('debug=true')) {
      createPerformancePanel();
    }

    console.log('[WebVitals] Initialized');
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
