const http = require('http');
const crypto = require('crypto');

const server = http.createServer((req, res) => {
  console.log('Request:', req.url);

  if (req.url === '/') {
    res.writeHead(200, { 'Content-Type': 'text/html' });
    res.end('<h1>Hello from simple server</h1>');
  } else if (req.url === '/test') {
    try {
      const random = crypto.randomBytes(8).toString('hex');
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ success: true, random }));
    } catch (err) {
      res.writeHead(500, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ success: false, error: err.message }));
    }
  } else {
    res.writeHead(404);
    res.end('Not found');
  }
});

server.listen(3002, () => {
  console.log('Test server on http://localhost:3002');
});
