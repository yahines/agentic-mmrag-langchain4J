import { Component } from '@angular/core';
import {HttpClient, HttpDownloadProgressEvent, HttpEventType} from "@angular/common/http";
import {FormsModule} from "@angular/forms";
import {MarkdownModule} from "ngx-markdown";

@Component({
  selector: 'app-chat-ui',
  standalone: true,
  imports: [FormsModule, MarkdownModule],
  templateUrl: './chat-ui.component.html',
  styleUrl: './chat-ui.component.css'
})
export class ChatUiComponent {
  query : any;
  response : any;
  constructor(private http : HttpClient) {
  }

 askAgent() {
   this.response = "";
    this.http.get("http://localhost:8090/askAssistant?query="+this.query,
      {responseType: 'text', observe : 'events', reportProgress : true})
      .subscribe({
        next : evt => {
          if(evt.type === HttpEventType.DownloadProgress) {
            this.response = (evt as HttpDownloadProgressEvent).partialText;
            }
        },
        error : err => {
          console.log(err);
        },
        complete : () => {
        }
      })
 }
}
