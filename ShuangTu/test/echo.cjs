const net=require('net'),udp=require('dgram');
for (const host of ['127.0.0.1','::1']){
net.createServer(s=>{s.on('error',()=>{});s.once('data',b=>s.end(b.toString()==='bulk'?Buffer.alloc(1200000):'pong:'+b))}).listen(18761,host)
let d=udp.createSocket(host==='::1'?'udp6':'udp4');d.on('message',(b,a)=>d.send('pong:'+b,a.port,a.address));d.bind(18761,host)
}
setTimeout(()=>process.exit(0),600000)
