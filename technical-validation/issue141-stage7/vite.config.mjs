import {defineConfig} from '../issue141-stage2/node_modules/vite/dist/node/index.js'
import react from '../issue141-stage2/node_modules/@vitejs/plugin-react/dist/index.js'
import tailwindcss from '../issue141-stage2/node_modules/@tailwindcss/vite/dist/index.mjs'
import {fileURLToPath} from 'node:url'
const path=value=>fileURLToPath(new URL(value,import.meta.url))
export default defineConfig({plugins:[react(),tailwindcss()],publicDir:path('../../frontend/public'),
  resolve:{alias:[{find:/^react-dom(\/.*)?$/,replacement:path('../issue141-stage2/node_modules/react-dom')+'$1'},
    {find:/^react(\/.*)?$/,replacement:path('../issue141-stage2/node_modules/react')+'$1'},
    {find:'i18next',replacement:path('../issue141-stage2/node_modules/i18next/dist/esm/i18next.js')},
    {find:'react-i18next',replacement:path('../issue141-stage2/node_modules/react-i18next/dist/es/index.js')}],dedupe:['react','react-dom']},
  server:{host:'127.0.0.1',port:18147,strictPort:true,fs:{allow:[path('../..')]}}})
